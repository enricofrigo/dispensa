package eu.frigo.dispensa.activity;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.SyncLogAdapter;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.data.sync.SyncOutbox;
import eu.frigo.dispensa.sync.core.engine.InstallationIdProvider;
import eu.frigo.dispensa.sync.core.engine.PantryOutboxItem;
import eu.frigo.dispensa.sync.core.engine.RemoteLogStore;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryLogEntry;
import eu.frigo.dispensa.sync.core.policy.LogRetentionPolicy;
import eu.frigo.dispensa.sync.core.store.SharedFolderStore;
import eu.frigo.dispensa.sync.sharing.PantrySharingService;
import eu.frigo.dispensa.sync.sharing.SharingProvider;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class SyncLogActivity extends AppCompatActivity {

    public static final String EXTRA_PANTRY = "extra_pantry";

    private enum FilterMode { ALL, PENDING, UPDATES, DELETES }

    private RecyclerView rvLog;
    private ProgressBar progressBar;
    private TextView tvEmpty;
    private SwipeRefreshLayout swipeRefresh;
    private SyncLogAdapter adapter;
    private Dispensa currentDispensa;
    private FilterMode currentFilter = FilterMode.ALL;

    private final List<PantryLogEntry> allEntries = new ArrayList<>();
    private final CompositeDisposable disposables = new CompositeDisposable();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sync_log);

        MaterialToolbar toolbar = findViewById(R.id.toolbar_sync_log);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        rvLog = findViewById(R.id.rv_sync_log);
        progressBar = findViewById(R.id.progress_sync_log);
        tvEmpty = findViewById(R.id.tv_empty_sync_log);
        swipeRefresh = findViewById(R.id.swipe_refresh_sync_log);
        ChipGroup chipGroup = findViewById(R.id.chip_group_sync_log_filter);

        rvLog.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SyncLogAdapter();
        rvLog.setAdapter(adapter);

        currentDispensa = IntentCompat.getSerializableExtra(getIntent(), EXTRA_PANTRY, Dispensa.class);
        if (currentDispensa != null && getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(currentDispensa.getName());
        }

        chipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chip_filter_pending) {
                currentFilter = FilterMode.PENDING;
            } else if (id == R.id.chip_filter_updates) {
                currentFilter = FilterMode.UPDATES;
            } else if (id == R.id.chip_filter_deletes) {
                currentFilter = FilterMode.DELETES;
            } else {
                currentFilter = FilterMode.ALL;
            }
            applyFilter();
        });

        swipeRefresh.setOnRefreshListener(() -> {
            if (currentDispensa != null) {
                loadLogs(currentDispensa.id, true);
            } else {
                swipeRefresh.setRefreshing(false);
            }
        });

        if (currentDispensa != null) {
            loadLogs(currentDispensa.id, false);
        } else {
            tvEmpty.setVisibility(View.VISIBLE);
        }
    }

    private void loadLogs(int pantryId, boolean isRefresh) {
        if (!isRefresh) {
            progressBar.setVisibility(View.VISIBLE);
        }
        tvEmpty.setVisibility(View.GONE);

        disposables.add(Single.fromCallable(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            Dispensa dispensa = currentDispensa != null
                    ? currentDispensa
                    : db.dispensaDao().getDispensaByIdSync(pantryId);
            JoinedPantryConfig config = db.joinedPantryConfigDao().getConfigByDispensaId(pantryId);

            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            String deviceId = InstallationIdProvider.getOrCreateInstallationId(this);
            String deviceName = prefs.getString(SyncManager.KEY_DEVICE_NAME, android.os.Build.MODEL);
            LogRetentionPolicy policy = LogRetentionPolicy.fromStrings(
                    prefs.getString(SyncManager.KEY_LOG_MAX_AGE_DAYS, null),
                    prefs.getString(SyncManager.KEY_LOG_MAX_FILE_BYTES, null)
            );

            List<PantryLogEntry> combined = new ArrayList<>();

            // 1. Local pending changes (always shown at top)
            List<SyncOutbox> pendingRows = db.syncOutboxDao().getPendingChangesSync(pantryId);
            if (pendingRows != null) {
                for (SyncOutbox row : pendingRows) {
                    PantryOutboxItem item = new PantryOutboxItem(row.syncId, row.dataType, row.payload, row.timestamp);
                    PantryLogEntry entry = RemoteLogStore.fromOutboxItem(item, deviceId, deviceName);
                    if (entry != null) {
                        combined.add(entry);
                    }
                }
            }
            combined.sort((a, b) -> Long.compare(b.timestamp, a.timestamp));

            // 2. Remote logs fetched on-demand
            String providerId = (config != null && config.providerId != null) ? config.providerId : "webdav";
            SharingProvider provider = PantrySharingService.getInstance().getProvider(providerId);
            if (provider != null && provider.isConfigured(this) && dispensa != null) {
                SharedFolderStore store = provider.createStore(this, dispensa, config);
                String pantryBasePath = provider.getPantryPath(this, dispensa, config);
                RemoteLogStore logStore = new RemoteLogStore(store, pantryBasePath);
                List<PantryLogEntry> remoteEntries = logStore.loadEntries(System.currentTimeMillis(), policy);
                combined.addAll(remoteEntries);
            }

            return combined;
        })
        .subscribeOn(Schedulers.io())
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(entries -> {
            progressBar.setVisibility(View.GONE);
            swipeRefresh.setRefreshing(false);
            allEntries.clear();
            allEntries.addAll(entries);
            applyFilter();
        }, error -> {
            progressBar.setVisibility(View.GONE);
            swipeRefresh.setRefreshing(false);
            Toast.makeText(this, getString(R.string.sync_log_load_error), Toast.LENGTH_SHORT).show();
            applyFilter();
        }));
    }

    private void applyFilter() {
        List<PantryLogEntry> filtered = new ArrayList<>();
        for (PantryLogEntry entry : allEntries) {
            boolean isDelete = entry.action != null && entry.action.startsWith("DELETE_");
            switch (currentFilter) {
                case PENDING:
                    if (entry.pending) filtered.add(entry);
                    break;
                case UPDATES:
                    if (!isDelete) filtered.add(entry);
                    break;
                case DELETES:
                    if (isDelete) filtered.add(entry);
                    break;
                case ALL:
                default:
                    filtered.add(entry);
                    break;
            }
        }
        adapter.submitList(filtered);
        tvEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onDestroy() {
        disposables.clear();
        super.onDestroy();
    }
}

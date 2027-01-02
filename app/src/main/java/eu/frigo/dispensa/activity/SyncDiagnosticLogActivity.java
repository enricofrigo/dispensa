package eu.frigo.dispensa.activity;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;

import java.util.List;

import eu.frigo.dispensa.BuildConfig;
import eu.frigo.dispensa.R;
import eu.frigo.dispensa.sync.core.engine.SyncDiagnosticLog;

public class SyncDiagnosticLogActivity extends AppCompatActivity {

    private TextView tvLogContent;
    private TextView tvEmpty;
    private ScrollView scrollLog;
    private boolean errorsOnly = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sync_diagnostic_log);

        SyncDiagnosticLog.init(this);

        MaterialToolbar toolbar = findViewById(R.id.toolbar_sync_diagnostic_log);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.title_sync_diagnostic_log);
        }

        tvLogContent = findViewById(R.id.tv_diag_log_content);
        tvEmpty = findViewById(R.id.tv_empty_diag_log);
        scrollLog = findViewById(R.id.scroll_diag_log);

        ChipGroup chipGroup = findViewById(R.id.chip_group_diag_filter);
        chipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            errorsOnly = checkedIds.contains(R.id.chip_diag_errors);
            renderLog();
        });

        findViewById(R.id.btn_diag_copy).setOnClickListener(v -> copyLog());
        findViewById(R.id.btn_diag_share).setOnClickListener(v -> shareLog());
        findViewById(R.id.btn_diag_clear).setOnClickListener(v -> confirmClear());

        renderLog();
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderLog();
    }

    private String buildHeader() {
        return "Dispensa " + BuildConfig.VERSION_NAME
                + " (" + BuildConfig.FLAVOR + ")"
                + " | Android API " + Build.VERSION.SDK_INT
                + " | " + Build.MANUFACTURER + " " + Build.MODEL;
    }

    private void renderLog() {
        List<SyncDiagnosticLog.Entry> entries = SyncDiagnosticLog.getEntries();
        boolean hasMatching = false;
        for (SyncDiagnosticLog.Entry e : entries) {
            if (!errorsOnly
                    || SyncDiagnosticLog.LEVEL_ERROR.equals(e.level)
                    || SyncDiagnosticLog.LEVEL_WARN.equals(e.level)) {
                hasMatching = true;
                break;
            }
        }

        if (!hasMatching) {
            scrollLog.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            tvLogContent.setText("");
        } else {
            scrollLog.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);
            tvLogContent.setText(SyncDiagnosticLog.formatForExport(entries, errorsOnly, null));
        }
    }

    private void copyLog() {
        String text = SyncDiagnosticLog.formatForExport(SyncDiagnosticLog.getEntries(), errorsOnly, buildHeader());
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.title_sync_diagnostic_log), text));
            Toast.makeText(this, R.string.sync_diag_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void shareLog() {
        String text = SyncDiagnosticLog.formatForExport(SyncDiagnosticLog.getEntries(), errorsOnly, buildHeader());
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.title_sync_diagnostic_log));
        shareIntent.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(shareIntent, getString(R.string.sync_diag_share)));
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.sync_diag_clear_confirm_title)
                .setMessage(R.string.sync_diag_clear_confirm_message)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    SyncDiagnosticLog.clear();
                    renderLog();
                    Toast.makeText(this, R.string.sync_diag_cleared, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}

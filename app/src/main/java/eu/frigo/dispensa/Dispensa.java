package eu.frigo.dispensa;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import androidx.lifecycle.ProcessLifecycleOwner;

import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.sync.core.engine.SyncCoordinatorImpl;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.lifecycle.AppLifecycleObserver;
import eu.frigo.dispensa.sync.local.LocalSafSyncProviderLoader;
import eu.frigo.dispensa.sync.webdav.WebDavSyncProviderLoader;
import eu.frigo.dispensa.util.SampleProductsSeeder;
import eu.frigo.dispensa.util.ThemeHelper;
import eu.frigo.dispensa.work.ExpiryCheckWorker;
import eu.frigo.dispensa.work.ExpiryCheckWorkerScheduler;

public class Dispensa extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ThemeHelper.applyTheme(this);
        createNotificationChannel();
        ExpiryCheckWorkerScheduler.scheduleWorker(this);
        eu.frigo.dispensa.shortcut.AppShortcutHelper.publishDynamicShortcuts(this);

        // Registra il seeder dei prodotti di esempio prima del primo accesso al database
        AppDatabase.setInitialDataSeeder(new SampleProductsSeeder());

        // Pulisce le immagini con percorsi non validi o orfani all'avvio dell'app
        eu.frigo.dispensa.data.Repository.cleanOrphanImages(this, null);

        // Initialize Sync providers and loaders via flavor initializer
        eu.frigo.dispensa.sync.SyncFlavorInitializer.initialize(this);
        SyncCoordinatorImpl coordinator = SyncCoordinatorImpl.getInstance(this);
        ProcessLifecycleOwner.get().getLifecycle().addObserver(
                new AppLifecycleObserver(coordinator)
        );
    }
    private void createNotificationChannel() {
        CharSequence name = getString(R.string.expiry_notification_channel_name);
        int importance = NotificationManager.IMPORTANCE_DEFAULT;
        NotificationChannel channel = new NotificationChannel(ExpiryCheckWorker.CHANNEL_ID, name, importance);

        NotificationManager notificationManager = getSystemService(NotificationManager.class);
        if (notificationManager != null) {
            notificationManager.createNotificationChannel(channel);
        }
    }
}
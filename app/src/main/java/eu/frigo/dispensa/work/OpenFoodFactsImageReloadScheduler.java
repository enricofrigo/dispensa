package eu.frigo.dispensa.work;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Schedules and exposes status for {@link OpenFoodFactsImageReloadWorker}.
 */
public final class OpenFoodFactsImageReloadScheduler {

    public static final String UNIQUE_WORK_NAME = "off_image_reload_work";
    public static final String WORK_TAG = "offImageReloadWork";

    private OpenFoodFactsImageReloadScheduler() {
    }

    public static void enqueueForAllPantries(@NonNull Context context) {
        enqueue(context, -1);
    }

    public static void enqueueForDispensa(@NonNull Context context, int dispensaId) {
        enqueue(context, dispensaId);
    }

    private static void enqueue(@NonNull Context context, int dispensaId) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        Data input = new Data.Builder()
                .putInt(OpenFoodFactsImageReloadWorker.KEY_DISPENSA_ID, dispensaId)
                .build();

        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(OpenFoodFactsImageReloadWorker.class)
                .setConstraints(constraints)
                .setInputData(input)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(WORK_TAG)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request);
    }

    @NonNull
    public static LiveData<List<WorkInfo>> getWorkInfosLiveData(@NonNull Context context) {
        return WorkManager.getInstance(context.getApplicationContext())
                .getWorkInfosForUniqueWorkLiveData(UNIQUE_WORK_NAME);
    }
}

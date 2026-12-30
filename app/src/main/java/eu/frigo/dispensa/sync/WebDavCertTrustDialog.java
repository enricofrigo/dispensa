package eu.frigo.dispensa.sync;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.DateFormat;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.sync.webdav.client.WebDavCertInfo;

/**
 * Shared Material 3 confirmation dialog for Trust-On-First-Use (TOFU) pinning of self-signed
 * WebDAV HTTPS certificates.
 */
public final class WebDavCertTrustDialog {

    private WebDavCertTrustDialog() {}

    public static void show(
            @NonNull Context context,
            @NonNull WebDavCertInfo certInfo,
            boolean pinMismatch,
            @Nullable String qrFingerprint,
            @NonNull Runnable onTrust,
            @NonNull Runnable onCancel
    ) {
        int titleRes = pinMismatch
                ? R.string.sync_webdav_cert_changed_title
                : R.string.sync_webdav_cert_untrusted_title;

        ScrollView scrollView = new ScrollView(context);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(context, 24);
        int padV = dp(context, 12);
        container.setPadding(padH, padV, padH, padV);
        scrollView.addView(container);

        String intro = pinMismatch
                ? context.getString(R.string.sync_webdav_cert_changed_message, certInfo.origin)
                : context.getString(R.string.sync_webdav_cert_untrusted_message, certInfo.origin);
        addText(container, context, intro, false, false, false);

        if (qrFingerprint != null && !qrFingerprint.trim().isEmpty()) {
            boolean matchesQr = qrFingerprint.equalsIgnoreCase(certInfo.sha256Fingerprint);
            int qrMsgRes = matchesQr
                    ? R.string.sync_webdav_cert_matches_qr
                    : R.string.sync_webdav_cert_differs_from_qr;
            addText(container, context, context.getString(qrMsgRes), true, false, !matchesQr);
        }

        if (certInfo.expired) {
            DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM);
            String dateStr = certInfo.notAfter != null ? df.format(certInfo.notAfter) : "-";
            addText(container, context, context.getString(R.string.sync_webdav_cert_expired_warning, dateStr), true, false, true);
        }

        String subject = certInfo.subject != null && !certInfo.subject.isEmpty() ? certInfo.subject : "-";
        String issuer = certInfo.issuer != null && !certInfo.issuer.isEmpty() ? certInfo.issuer : "-";
        DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM);
        String validFrom = certInfo.notBefore != null ? df.format(certInfo.notBefore) : "-";
        String validTo = certInfo.notAfter != null ? df.format(certInfo.notAfter) : "-";

        addText(container, context, context.getString(R.string.sync_webdav_cert_details, subject, issuer, validFrom, validTo), false, false, false);
        addText(container, context, context.getString(R.string.sync_webdav_cert_fingerprint_label), true, false, false);
        addText(container, context, certInfo.sha256Fingerprint, false, true, false);

        new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setView(scrollView)
                .setPositiveButton(R.string.sync_webdav_cert_trust_action, (dialog, which) -> onTrust.run())
                .setNegativeButton(R.string.cancel, (dialog, which) -> onCancel.run())
                .setOnCancelListener(dialog -> onCancel.run())
                .show();
    }

    private static void addText(
            LinearLayout parent,
            Context context,
            String text,
            boolean bold,
            boolean monospace,
            boolean warningColor
    ) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, monospace ? 12 : 14);
        tv.setTextIsSelectable(monospace);
        if (monospace) {
            tv.setTypeface(Typeface.MONOSPACE);
        } else if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        if (warningColor) {
            int errorColor = MaterialColors.getColor(
                    context,
                    com.google.android.material.R.attr.colorError,
                    0xFFB3261E
            );
            tv.setTextColor(errorColor);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = dp(context, 8);
        parent.addView(tv, lp);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}

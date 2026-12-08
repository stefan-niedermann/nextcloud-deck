package it.niedermann.nextcloud.deck.util;

import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import it.niedermann.nextcloud.deck.model.Account;

public final class ExternalImageUtil {

    private ExternalImageUtil() {
        throw new UnsupportedOperationException("This class must not get instantiated");
    }

    public static boolean shouldRenderImage(
            @Nullable Account account,
            @NonNull String url,
            boolean alwaysShowExternalImages,
            boolean isShownForSession,
            @NonNull Runnable onAsk
    ) {
        if (isImageFromSameInstance(account, url)) {
            return true;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return true;
        }
        if (alwaysShowExternalImages || isShownForSession) {
            return true;
        }
        onAsk.run();
        return false;
    }

    private static boolean isImageFromSameInstance(@Nullable Account account, @Nullable String imageUrl) {
        return account != null && isImageFromSameInstance(account.getUrl(), imageUrl);
    }

    private static boolean isImageFromSameInstance(@Nullable String accountUrl, @Nullable String imageUrl) {
        if (TextUtils.isEmpty(accountUrl) || TextUtils.isEmpty(imageUrl)) {
            return false;
        }

        final var accountUri = Uri.parse(accountUrl);
        final var imageUri = Uri.parse(imageUrl);

        final var accountScheme = accountUri.getScheme();
        final var imageScheme = imageUri.getScheme();
        if (TextUtils.isEmpty(accountScheme) || TextUtils.isEmpty(imageScheme) || !accountScheme.equalsIgnoreCase(imageScheme)) {
            return false;
        }

        final var accountHost = accountUri.getHost();
        final var imageHost = imageUri.getHost();
        if (TextUtils.isEmpty(accountHost) || TextUtils.isEmpty(imageHost) || !accountHost.equalsIgnoreCase(imageHost)) {
            return false;
        }

        if (getEffectivePort(accountUri) != getEffectivePort(imageUri)) {
            return false;
        }

        final var accountPath = normalizePath(accountUri.getPath());
        final var imagePath = normalizePath(imageUri.getPath());

        if (accountPath.isEmpty()) {
            return true;
        }

        return imagePath.equals(accountPath) || imagePath.startsWith(accountPath + "/");
    }

    private static int getEffectivePort(@NonNull Uri uri) {
        final int port = uri.getPort();
        if (port != -1) {
            return port;
        }
        final var scheme = uri.getScheme();
        if ("https".equalsIgnoreCase(scheme)) {
            return 443;
        }
        if ("http".equalsIgnoreCase(scheme)) {
            return 80;
        }
        return -1;
    }

    @NonNull
    private static String normalizePath(@Nullable String path) {
        if (path == null) {
            return "";
        }
        String normalized = path;
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}

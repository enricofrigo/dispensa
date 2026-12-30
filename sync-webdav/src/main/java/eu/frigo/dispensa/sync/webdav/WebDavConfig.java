package eu.frigo.dispensa.sync.webdav;

public class WebDavConfig {
    public final String url;
    public final String username;
    public final String password;
    public final String path;
    public final String pantryKey;
    public final String pantryName;
    public final String ownerDeviceId;
    public final String remoteId;
    public final boolean isShared;
    public final String certFingerprint;

    public WebDavConfig(String url, String username, String password, String path, String pantryKey, String pantryName, String ownerDeviceId, String remoteId, boolean isShared) {
        this(url, username, password, path, pantryKey, pantryName, ownerDeviceId, remoteId, isShared, null);
    }

    public WebDavConfig(String url, String username, String password, String path, String pantryKey, String pantryName, String ownerDeviceId, String remoteId, boolean isShared, String certFingerprint) {
        this.url = url;
        this.username = username;
        this.password = password;
        this.path = path;
        this.pantryKey = pantryKey;
        this.pantryName = pantryName;
        this.ownerDeviceId = ownerDeviceId;
        this.remoteId = remoteId;
        this.isShared = isShared;
        this.certFingerprint = certFingerprint;
    }
}

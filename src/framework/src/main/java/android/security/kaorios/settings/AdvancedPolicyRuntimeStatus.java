package android.security.kaorios.settings;

import android.os.Parcel;
import android.os.Parcelable;
import org.lsposed.lsparanoid.Obfuscate;

/** Read-only metadata for the snapshot currently held by system_server. */
@Obfuscate
public final class AdvancedPolicyRuntimeStatus implements Parcelable {
    public final boolean serviceReady;
    public final boolean enabled;
    public final String generationToken;

    public AdvancedPolicyRuntimeStatus(boolean serviceReady, boolean enabled, String generationToken) {
        this.serviceReady = serviceReady;
        this.enabled = enabled;
        this.generationToken = generationToken;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(serviceReady ? 1 : 0);
        dest.writeInt(enabled ? 1 : 0);
        dest.writeString(generationToken);
    }

    @Override
    public int describeContents() { return 0; }

    public static final Creator<AdvancedPolicyRuntimeStatus> CREATOR = new Creator<AdvancedPolicyRuntimeStatus>() {
        @Override
        public AdvancedPolicyRuntimeStatus createFromParcel(Parcel in) {
            return new AdvancedPolicyRuntimeStatus(in.readInt() != 0, in.readInt() != 0, in.readString());
        }

        @Override
        public AdvancedPolicyRuntimeStatus[] newArray(int size) {
            return new AdvancedPolicyRuntimeStatus[size];
        }
    };
}

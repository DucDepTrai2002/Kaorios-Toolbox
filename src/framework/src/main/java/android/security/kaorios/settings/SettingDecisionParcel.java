package android.security.kaorios.settings;

import android.os.Parcel;
import android.os.Parcelable;
import org.lsposed.lsparanoid.Obfuscate;

@Obfuscate
public final class SettingDecisionParcel implements Parcelable {
    public static final int TYPE_STOCK = 0;
    public static final int TYPE_VALUE = 1;
    public static final int TYPE_REMOVE = 2;

    public static final SettingDecisionParcel STOCK = new SettingDecisionParcel(TYPE_STOCK, null);
    public static final SettingDecisionParcel REMOVE = new SettingDecisionParcel(TYPE_REMOVE, null);

    public final int type;
    public final String value;

    public SettingDecisionParcel(int type, String value) {
        this.type = type;
        this.value = value;
    }

    public static SettingDecisionParcel valueOf(String value) {
        return new SettingDecisionParcel(TYPE_VALUE, value);
    }

    protected SettingDecisionParcel(Parcel in) {
        this.type = in.readInt();
        this.value = in.readString();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeInt(type);
        dest.writeString(value);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<SettingDecisionParcel> CREATOR = new Creator<SettingDecisionParcel>() {
        @Override
        public SettingDecisionParcel createFromParcel(Parcel in) {
            return new SettingDecisionParcel(in);
        }

        @Override
        public SettingDecisionParcel[] newArray(int size) {
            return new SettingDecisionParcel[size];
        }
    };
}

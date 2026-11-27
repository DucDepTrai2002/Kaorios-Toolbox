package android.security.kaorios.settings;

import android.os.IBinder;
import android.os.ServiceManager;
import org.lsposed.lsparanoid.Obfuscate;

@Obfuscate
public final class ServiceManagerBridge {
    public static final String ADVANCED_POLICY_SERVICE = "kaorios_advanced_policy";

    private ServiceManagerBridge() {}

    public static IBinder getService(String name) {
        try {
            return ServiceManager.getService(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean addService(String name, IBinder service) {
        if (service == null) return false;
        try {
            ServiceManager.addService(name, service);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}

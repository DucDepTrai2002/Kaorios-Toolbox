package android.security.kaorios.settings;

import android.os.IBinder;
import org.lsposed.lsparanoid.Obfuscate;

@Obfuscate
public final class AdvancedPolicyClient {
    private static volatile IAdvancedPolicyService sService = null;
    private static final IBinder.DeathRecipient sDeathRecipient = new IBinder.DeathRecipient() {
        @Override
        public void binderDied() {
            sService = null;
        }
    };

    private AdvancedPolicyClient() {}

    public static IAdvancedPolicyService getService() {
        IAdvancedPolicyService service = sService;
        if (service != null && service.asBinder().isBinderAlive()) {
            return service;
        }
        synchronized (AdvancedPolicyClient.class) {
            service = sService;
            if (service != null && service.asBinder().isBinderAlive()) {
                return service;
            }
            IBinder binder = ServiceManagerBridge.getService(ServiceManagerBridge.ADVANCED_POLICY_SERVICE);
            if (binder != null) {
                try {
                    binder.linkToDeath(sDeathRecipient, 0);
                } catch (Throwable ignored) {
                }
                service = IAdvancedPolicyService.Stub.asInterface(binder);
                sService = service;
                return service;
            }
            return null;
        }
    }

    public static AdvancedPolicyRuntimeStatus getRuntimeStatus() {
        try {
            IAdvancedPolicyService service = getService();
            return service != null ? service.getRuntimeStatus() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void resetForTest() {
        sService = null;
    }
}

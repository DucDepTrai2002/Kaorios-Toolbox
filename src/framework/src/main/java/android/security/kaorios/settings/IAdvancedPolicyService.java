package android.security.kaorios.settings;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import org.lsposed.lsparanoid.Obfuscate;

@Obfuscate
public interface IAdvancedPolicyService extends IInterface {
    String DESCRIPTOR = "android.security.kaorios.settings.IAdvancedPolicyService";
    int TRANSACTION_evaluateSetting = IBinder.FIRST_CALL_TRANSACTION + 0;
    int TRANSACTION_getRuntimeStatus = IBinder.FIRST_CALL_TRANSACTION + 1;

    SettingDecisionParcel evaluateSetting(int callingUid, String namespace, String name) throws RemoteException;

    AdvancedPolicyRuntimeStatus getRuntimeStatus() throws RemoteException;

    abstract class Stub extends Binder implements IAdvancedPolicyService {
        public Stub() {
            attachInterface(this, DESCRIPTOR);
        }

        public static IAdvancedPolicyService asInterface(IBinder obj) {
            if (obj == null) {
                return null;
            }
            IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
            if (iin instanceof IAdvancedPolicyService) {
                return (IAdvancedPolicyService) iin;
            }
            return new Proxy(obj);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == TRANSACTION_evaluateSetting) {
                data.enforceInterface(DESCRIPTOR);
                int callingUid = data.readInt();
                String namespace = data.readString();
                String name = data.readString();
                SettingDecisionParcel result = evaluateSetting(callingUid, namespace, name);
                reply.writeNoException();
                if (result != null) {
                    reply.writeInt(1);
                    result.writeToParcel(reply, 0);
                } else {
                    reply.writeInt(0);
                }
                return true;
            }
            if (code == TRANSACTION_getRuntimeStatus) {
                data.enforceInterface(DESCRIPTOR);
                AdvancedPolicyRuntimeStatus result = getRuntimeStatus();
                reply.writeNoException();
                reply.writeInt(result != null ? 1 : 0);
                if (result != null) result.writeToParcel(reply, 0);
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }

        private static class Proxy implements IAdvancedPolicyService {
            private final IBinder mRemote;

            Proxy(IBinder remote) {
                mRemote = remote;
            }

            @Override
            public IBinder asBinder() {
                return mRemote;
            }

            @Override
            public AdvancedPolicyRuntimeStatus getRuntimeStatus() throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    // Older framework services have no status transaction: never infer local state.
                    if (!mRemote.transact(TRANSACTION_getRuntimeStatus, data, reply, 0)) return null;
                    reply.readException();
                    return reply.readInt() != 0 ? AdvancedPolicyRuntimeStatus.CREATOR.createFromParcel(reply) : null;
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public SettingDecisionParcel evaluateSetting(int callingUid, String namespace, String name) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeInt(callingUid);
                    data.writeString(namespace);
                    data.writeString(name);
                    mRemote.transact(TRANSACTION_evaluateSetting, data, reply, 0);
                    reply.readException();
                    if (reply.readInt() != 0) {
                        return SettingDecisionParcel.CREATOR.createFromParcel(reply);
                    } else {
                        return null;
                    }
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }
        }
    }
}

package com.ariospe.wheelskip.shizuku;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;

/**
 * 手写 AIDL：App 进程 <-> Shizuku UserService（shell 进程）之间的接口。
 *
 * <p>不使用 aidl 工具生成，是为了让这个仓库在没有 Gradle / Android Studio 的环境里
 * 也能用 SDK 自带工具直接构建。事务号与 {@code Shizuku} 服务端约定一致：
 * destroy 固定为 16777114（见 Shizuku-API 的 USER_SERVICE_TRANSACTION_destroy）。
 */
public interface IInputService extends IInterface {
    String DESCRIPTOR = "com.ariospe.wheelskip.shizuku.IInputService";

    int TRANSACTION_destroy = 16777114;
    int TRANSACTION_getUid = 1;
    int TRANSACTION_scroll = 2;

    /** 返回注入服务所在进程的 uid，正常应为 2000（shell）。 */
    int getUid() throws RemoteException;

    /** 在 (x, y) 处注入一次 ACTION_SCROLL（鼠标滚轮）事件。 */
    boolean scroll(int x, int y, float vScroll, int displayId) throws RemoteException;

    void destroy() throws RemoteException;

    abstract class Stub extends Binder implements IInputService {
        public Stub() {
            attachInterface(this, DESCRIPTOR);
        }

        public static IInputService asInterface(IBinder obj) {
            if (obj == null) {
                return null;
            }
            IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
            if (iin instanceof IInputService) {
                return (IInputService) iin;
            }
            return new Proxy(obj);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            switch (code) {
                case TRANSACTION_destroy: {
                    data.enforceInterface(DESCRIPTOR);
                    destroy();
                    return true;
                }
                case TRANSACTION_getUid: {
                    data.enforceInterface(DESCRIPTOR);
                    int result = getUid();
                    reply.writeNoException();
                    reply.writeInt(result);
                    return true;
                }
                case TRANSACTION_scroll: {
                    data.enforceInterface(DESCRIPTOR);
                    int x = data.readInt();
                    int y = data.readInt();
                    float vScroll = data.readFloat();
                    int displayId = data.readInt();
                    boolean result = scroll(x, y, vScroll, displayId);
                    reply.writeNoException();
                    reply.writeInt(result ? 1 : 0);
                    return true;
                }
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }

        private static class Proxy implements IInputService {
            private final IBinder remote;

            Proxy(IBinder remote) {
                this.remote = remote;
            }

            @Override
            public IBinder asBinder() {
                return remote;
            }

            public String getInterfaceDescriptor() {
                return DESCRIPTOR;
            }

            @Override
            public int getUid() throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    remote.transact(TRANSACTION_getUid, data, reply, 0);
                    reply.readException();
                    return reply.readInt();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public boolean scroll(int x, int y, float vScroll, int displayId) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeInt(x);
                    data.writeInt(y);
                    data.writeFloat(vScroll);
                    data.writeInt(displayId);
                    remote.transact(TRANSACTION_scroll, data, reply, 0);
                    reply.readException();
                    return reply.readInt() != 0;
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public void destroy() throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    remote.transact(TRANSACTION_destroy, data, reply, IBinder.FLAG_ONEWAY);
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }
        }
    }
}

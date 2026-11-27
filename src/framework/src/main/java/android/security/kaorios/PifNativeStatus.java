package android.security.kaorios;

public final class PifNativeStatus {
    public enum State {
        DISABLED,
        MISSING_LIBRARY,
        LOAD_FAILED,
        DEPENDENCY_MISSING,
        INITIALIZATION_FAILED,
        INVALID_INPUT,
        UNSUPPORTED_ABI,
        VERSION_MISMATCH,
        READY
    }

    private final State state;
    private final String detail;
    private final String moduleVersion;
    private final int apiVersion;
    private final String abi;

    public PifNativeStatus(State state, String detail) {
        this(state, detail, "", 0, "");
    }

    public PifNativeStatus(State state, String detail, String moduleVersion, int apiVersion, String abi) {
        this.state = state != null ? state : State.INITIALIZATION_FAILED;
        this.detail = detail == null ? "" : detail;
        this.moduleVersion = moduleVersion == null ? "" : moduleVersion;
        this.apiVersion = apiVersion;
        this.abi = abi == null ? "" : abi;
    }

    public State getState() { return state; }
    public String getDetail() { return detail; }
    public String getModuleVersion() { return moduleVersion; }
    public int getApiVersion() { return apiVersion; }
    public String getAbi() { return abi; }
    public boolean isReady() { return state == State.READY; }

    @Override
    public String toString() {
        return "PifNativeStatus{" +
                "state=" + state +
                ", detail='" + detail + '\'' +
                ", moduleVersion='" + moduleVersion + '\'' +
                ", apiVersion=" + apiVersion +
                ", abi='" + abi + '\'' +
                '}';
    }
}

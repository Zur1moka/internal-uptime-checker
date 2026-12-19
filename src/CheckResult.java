public class CheckResult {
    public final boolean up;
    public final int statusCode;
    public final long responseTimeMs;
    public final String errorType;
    public final String detail;
    public final String checkedAt;

    public CheckResult(boolean up, int statusCode, long responseTimeMs,
                       String errorType, String detail, String checkedAt) {
        this.up = up;
        this.statusCode = statusCode;
        this.responseTimeMs = responseTimeMs;
        this.errorType = errorType;
        this.detail = detail;
        this.checkedAt = checkedAt;
    }
}

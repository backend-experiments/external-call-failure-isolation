package experiment.isolation;

/** 비교 대상. 생성 요청이 외부를 호출하는 방식만 다르다. */
public enum Device {
  NONE, POOL, TIMEOUT, RETRY_NOW, RETRY_BACKOFF, RETRY_KEY, BREAKER, BULKHEAD, OUTSIDE;

  int poolSize() {
    return this == POOL ? 24 : 8;
  }

  boolean hasTimeout() {
    return switch (this) {
      case NONE, POOL, BULKHEAD, OUTSIDE -> false;
      default -> true;
    };
  }

  boolean sendsIdempotencyKey() {
    return this == RETRY_KEY;
  }
}

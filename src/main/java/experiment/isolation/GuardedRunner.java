package experiment.isolation;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** 비교 대상마다 외부 호출에 장치 하나를 씌운다. */
@Component
public class GuardedRunner {

  private static final int MAX_CALLS = 3;
  private static final long FIRST_WAIT_MILLIS = 150;
  private static final int WAIT_MULTIPLIER = 3;

  private final ExternalRunner external;
  private final Device device;
  private final List<String> transitions = new CopyOnWriteArrayList<>();
  private final Retry retryNow = retry(_ -> 0L);
  private final Retry retryBackoff = retry(GuardedRunner::randomWait);
  private final Bulkhead bulkhead =
      Bulkhead.of("external",
          BulkheadConfig.custom().maxConcurrentCalls(4).maxWaitDuration(Duration.ZERO).build());
  private final CircuitBreaker breaker =
      CircuitBreaker.of("external",
          CircuitBreakerConfig.custom()
              .slidingWindowType(SlidingWindowType.COUNT_BASED)
              .slidingWindowSize(20)
              .minimumNumberOfCalls(10)
              .failureRateThreshold(50)
              .waitDurationInOpenState(Duration.ofSeconds(4))
              .permittedNumberOfCallsInHalfOpenState(3)
              .build());

  GuardedRunner(ExternalRunner external, Device device) {
    this.external = external;
    this.device = device;
    breaker.getEventPublisher().onStateTransition(e ->
        transitions.add(System.currentTimeMillis() + " " + e.getStateTransition().getToState()));
  }

  String create(String requestId) {
    Supplier<String> call = () -> external.create(requestId);
    return switch (device) {
      case RETRY_NOW -> retryNow.executeSupplier(call);
      case RETRY_BACKOFF, RETRY_KEY -> retryBackoff.executeSupplier(call);
      case BREAKER -> breaker.executeSupplier(call);
      case BULKHEAD -> bulkhead.executeSupplier(call);
      case NONE, POOL, TIMEOUT, OUTSIDE -> call.get();
    };
  }

  List<String> transitions() {
    return transitions;
  }

  /** 0 부터 상한까지 무작위. 상한은 시도마다 3배로 는다. */
  private static long randomWait(int attempt) {
    var limit = FIRST_WAIT_MILLIS * (long) Math.pow(WAIT_MULTIPLIER, attempt - 1);
    return ThreadLocalRandom.current().nextLong(limit + 1);
  }

  private static Retry retry(IntervalFunction wait) {
    return Retry.of("external",
        RetryConfig.custom()
            .maxAttempts(MAX_CALLS)
            .intervalFunction(wait)
            .retryExceptions(ExternalRunner.ExternalFailure.class)
            .build());
  }
}

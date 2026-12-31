package experiment.isolation;

import jakarta.annotation.PostConstruct;
import java.util.HashSet;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 주기적 대조. 외부에는 있고 DB 에는 없는 컨테이너를 외부에서 삭제한다. */
@Component
public class Reconciler {

  /** 처리 중인 요청을 지우지 않게, 요청 하나가 걸리는 최대 시간(약 3초)보다 오래된 것만 본다. */
  private static final long GRACE_MILLIS = 4_000;

  private final ContainerService containers;
  private final ExternalRunner external;
  private final boolean enabled;
  private final AtomicInteger deleted = new AtomicInteger();

  Reconciler(
      ContainerService containers,
      ExternalRunner external,
      @Value("${experiment.reconcile}") boolean enabled) {
    this.containers = containers;
    this.external = external;
    this.enabled = enabled;
  }

  @PostConstruct
  void start() {
    if (enabled) {
      Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().factory())
          .scheduleWithFixedDelay(this::reconcile, 2, 2, TimeUnit.SECONDS);
    }
  }

  int deleted() {
    return deleted.get();
  }

  private void reconcile() {
    try {
      var outside = external.list();
      var known = new HashSet<>(containers.externalIds());
      for (var line : outside) {
        var parts = line.split(" ");
        if (Long.parseLong(parts[1]) > GRACE_MILLIS && !known.contains(parts[0])) {
          external.delete(parts[0]);
          deleted.incrementAndGet();
        }
      }
    } catch (RuntimeException e) {
      System.err.println("대조 실패, 다음 주기에 다시 시도: " + e);
    }
  }
}

package experiment.isolation;

import jakarta.annotation.PostConstruct;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** 트랜잭션 밖 호출. 커밋된 작업을 작업자 4개가 꺼내 외부를 호출하고, 결과만 짧게 저장한다. */
@Component
public class OutsideWorker {

  private static final int WORKERS = 4;

  private final ContainerService containers;
  private final GuardedRunner runner;
  private final Device device;
  private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

  OutsideWorker(ContainerService containers, GuardedRunner runner, Device device) {
    this.containers = containers;
    this.runner = runner;
    this.device = device;
  }

  @PostConstruct
  void start() {
    if (device != Device.OUTSIDE) {
      return;
    }
    var workers = Executors.newFixedThreadPool(WORKERS, daemon());
    Executors.newSingleThreadScheduledExecutor(daemon()).scheduleWithFixedDelay(() -> {
      try {
        for (var requestId : containers.pending(WORKERS)) {
          if (inFlight.size() < WORKERS && inFlight.add(requestId)) {
            workers.submit(() -> run(requestId));
          }
        }
      } catch (RuntimeException e) {
        System.err.println("작업을 꺼내지 못함: " + e);
      }
    }, 0, 20, TimeUnit.MILLISECONDS);
  }

  private void run(String requestId) {
    try {
      containers.markRunning(requestId, runner.create(requestId));
    } catch (RuntimeException e) {
      System.err.println("외부 호출 실패, 다음에 다시 시도: " + e);
    } finally {
      inFlight.remove(requestId);
    }
  }

  private static java.util.concurrent.ThreadFactory daemon() {
    return Thread.ofPlatform().daemon().factory();
  }
}

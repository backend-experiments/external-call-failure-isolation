package experiment.isolation;

import com.zaxxer.hikari.metrics.IMetricsTracker;
import com.zaxxer.hikari.metrics.MetricsTrackerFactory;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** 커넥션을 얻지 못한 수와 커넥션을 쥔 시간을 모은다. */
@Component
public class PoolStats implements MetricsTrackerFactory {

  private final AtomicLong timeouts = new AtomicLong();
  private final ConcurrentLinkedQueue<Long> heldMillis = new ConcurrentLinkedQueue<>();

  @Override
  public IMetricsTracker create(String poolName, com.zaxxer.hikari.metrics.PoolStats poolStats) {
    return new IMetricsTracker() {
      @Override
      public void recordConnectionUsageMillis(long elapsed) {
        heldMillis.add(elapsed);
      }

      @Override
      public void recordConnectionTimeout() {
        timeouts.incrementAndGet();
      }
    };
  }

  Map<String, Object> snapshot() {
    List<Long> sorted = heldMillis.stream().sorted().toList();
    return Map.of(
        "connectionTimeouts", timeouts.get(),
        "connectionUses", sorted.size(),
        "maxHeldMillis", sorted.isEmpty() ? 0 : sorted.getLast());
  }
}

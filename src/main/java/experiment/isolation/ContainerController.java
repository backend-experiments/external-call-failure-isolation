package experiment.isolation;

import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class ContainerController {

  private final ContainerService containers;
  private final PoolStats pool;
  private final GuardedRunner runner;
  private final Reconciler reconciler;

  ContainerController(
      ContainerService containers, PoolStats pool, GuardedRunner runner, Reconciler reconciler) {
    this.containers = containers;
    this.pool = pool;
    this.runner = runner;
    this.reconciler = reconciler;
  }

  @PostMapping("/containers")
  void create(@RequestHeader("X-Request-Id") String requestId) {
    containers.create(requestId);
  }

  @GetMapping("/containers")
  List<Map<String, Object>> recent() {
    return containers.recent();
  }

  @GetMapping("/stats")
  Map<String, Object> stats() {
    return Map.of(
        "pool", pool.snapshot(),
        "breaker", runner.transitions(),
        "pending", containers.pendingCount(),
        "externalIds", containers.externalIds(),
        "reconcileDeleted", reconciler.deleted());
  }

  @ExceptionHandler
  ResponseEntity<String> failed(RuntimeException e) {
    return ResponseEntity.status(503).body(e.getClass().getSimpleName());
  }
}

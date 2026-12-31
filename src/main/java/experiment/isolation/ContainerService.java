package experiment.isolation;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ContainerService {

  private final JdbcClient jdbc;
  private final TransactionTemplate transaction;
  private final GuardedRunner runner;
  private final Device device;

  ContainerService(
      JdbcClient jdbc, TransactionTemplate transaction, GuardedRunner runner, Device device) {
    this.jdbc = jdbc;
    this.transaction = transaction;
    this.runner = runner;
    this.device = device;
  }

  /** 트랜잭션 밖 호출은 저장하고 바로 커밋한다. 나머지는 커넥션을 쥔 채 외부 응답을 기다린다. */
  void create(String requestId) {
    transaction.executeWithoutResult(_ -> {
      insert(requestId);
      if (device != Device.OUTSIDE) {
        markRunning(requestId, runner.create(requestId));
      }
    });
  }

  List<Map<String, Object>> recent() {
    return jdbc.sql("SELECT seq, request_id, status FROM container ORDER BY seq DESC LIMIT 20")
        .query().listOfRows();
  }

  List<String> pending(int limit) {
    return jdbc.sql("SELECT request_id FROM container WHERE status = 'PENDING' ORDER BY seq LIMIT ?")
        .param(limit).query(String.class).list();
  }

  long pendingCount() {
    return jdbc.sql("SELECT COUNT(*) FROM container WHERE status = 'PENDING'")
        .query(Long.class).single();
  }

  List<String> externalIds() {
    return jdbc.sql("SELECT external_id FROM container WHERE external_id IS NOT NULL")
        .query(String.class).list();
  }

  void markRunning(String requestId, String externalId) {
    jdbc.sql("UPDATE container SET status = 'RUNNING', external_id = ? WHERE request_id = ?")
        .params(externalId, requestId).update();
  }

  private void insert(String requestId) {
    jdbc.sql("INSERT INTO container (request_id, status) VALUES (?, 'PENDING')")
        .param(requestId).update();
  }
}

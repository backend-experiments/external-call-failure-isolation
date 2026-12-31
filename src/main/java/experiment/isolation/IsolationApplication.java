package experiment.isolation;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class IsolationApplication {

  static void main(String[] args) {
    SpringApplication.run(IsolationApplication.class, args);
  }

  @Bean
  Device device(@Value("${experiment.device}") Device device) {
    return device;
  }

  @Bean
  DataSource dataSource(
      Device device,
      PoolStats stats,
      @Value("${spring.datasource.url}") String url,
      @Value("${spring.datasource.username}") String username,
      @Value("${spring.datasource.password}") String password) {
    var pool = new HikariDataSource();
    pool.setJdbcUrl(url);
    pool.setUsername(username);
    pool.setPassword(password);
    pool.setMaximumPoolSize(device.poolSize());
    pool.setConnectionTimeout(1_000);
    pool.setMetricsTrackerFactory(stats);
    return pool;
  }
}

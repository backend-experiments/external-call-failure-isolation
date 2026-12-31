package experiment.isolation;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 외부 실행 서버 호출. 장치는 {@link GuardedRunner} 가 씌운다. */
@Component
public class ExternalRunner {

  static final Duration TIMEOUT = Duration.ofMillis(500);

  private final HttpClient http =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
  private final String url;
  private final Device device;

  ExternalRunner(@Value("${experiment.external-url}") String url, Device device) {
    this.url = url;
    this.device = device;
  }

  /** 외부가 만든 컨테이너의 ID 를 돌려준다. */
  String create(String requestId) {
    var request =
        HttpRequest.newBuilder(URI.create(url + "/containers"))
            .header("X-Request-Id", requestId)
            .POST(HttpRequest.BodyPublishers.noBody());
    if (device.hasTimeout()) {
      request.timeout(TIMEOUT);
    }
    if (device.sendsIdempotencyKey()) {
      request.header("Idempotency-Key", requestId);
    }
    return send(request.build());
  }

  /** 외부에 있는 컨테이너. 한 줄에 「ID 만든 뒤 지난 밀리초」. */
  List<String> list() {
    return send(HttpRequest.newBuilder(URI.create(url + "/containers")).build()).lines().toList();
  }

  void delete(String externalId) {
    send(HttpRequest.newBuilder(URI.create(url + "/containers/" + externalId)).DELETE().build());
  }

  private String send(HttpRequest request) {
    try {
      var response = http.send(request, BodyHandlers.ofString());
      if (response.statusCode() >= 300) {
        throw new ExternalFailure("status " + response.statusCode());
      }
      return response.body().strip();
    } catch (IOException e) {
      throw new ExternalFailure(e.toString());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ExternalFailure(e.toString());
    }
  }

  static class ExternalFailure extends RuntimeException {
    ExternalFailure(String message) {
      super(message);
    }
  }
}

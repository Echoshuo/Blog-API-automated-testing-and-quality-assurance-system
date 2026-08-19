package io.spring.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/**
 * E2E 全链路冒烟测试（改造产物）：走真实 HTTP + Spring Security FilterChain +
 * MyBatis + SQLite + Flyway schema，验证“注册->登录->发文->详情->点赞->评论”核心链路。
 *
 * <p>原仓库只有 WebMvcTest/MockBean 级别的接口测试，这里补的是真实启动应用的全栈冒烟层。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiE2eSmokeTest {

  @Autowired private TestRestTemplate rest;

  private final ObjectMapper mapper = new ObjectMapper();

  private final String username = "e2e_" + UUID.randomUUID().toString().substring(0, 8);
  private final String email = username + "@example.com";
  private final String password = "e2e123456";

  private String token;

  private HttpHeaders authHeaders() {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    return headers;
  }

  @Test
  void tags_endpoint_is_public_and_ok() {
    ResponseEntity<String> resp = rest.getForEntity("/tags", String.class);
    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).contains("tags");
  }

  @Test
  void register_login_create_article_favorite_comment_full_flow() {
    // 1. 注册
    registerUser();

    // 2. 用 JWT 获取当前用户
    ResponseEntity<String> currentUserResp =
        rest.exchange(
            "/user", HttpMethod.GET, new HttpEntity<>(authHeaders()), String.class);
    assertThat(currentUserResp.getStatusCode()).isEqualTo(HttpStatus.OK);
    JsonNode currentUserRoot = readJson(currentUserResp.getBody());
    assertThat(currentUserRoot.path("user").path("username").asText()).isEqualTo(username);

    // 3. 发布文章
    Map<String, Object> articleBody = new HashMap<>();
    Map<String, Object> article = new HashMap<>();
    article.put("title", "E2E 测试文章 " + username);
    article.put("description", "e2e description");
    article.put("body", "e2e body");
    articleBody.put("article", article);
    ResponseEntity<String> createResp =
        rest.exchange(
            "/articles",
            HttpMethod.POST,
            new HttpEntity<>(articleBody, authHeaders()),
            String.class);
    assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.OK);
    JsonNode createRoot = readJson(createResp.getBody());
    String slug = createRoot.path("article").path("slug").asText();
    assertThat(slug).isNotBlank();

    // 4. 按 slug 查详情
    ResponseEntity<String> detailResp =
        rest.exchange(
            "/articles/" + slug, HttpMethod.GET, new HttpEntity<>(authHeaders()), String.class);
    assertThat(detailResp.getStatusCode()).isEqualTo(HttpStatus.OK);

    // 5. 点赞
    ResponseEntity<String> favoriteResp =
        rest.exchange(
            "/articles/" + slug + "/favorite",
            HttpMethod.POST,
            new HttpEntity<>(authHeaders()),
            String.class);
    assertThat(favoriteResp.getStatusCode()).isEqualTo(HttpStatus.OK);
    JsonNode favoriteRoot = readJson(favoriteResp.getBody());
    assertThat(favoriteRoot.path("article").path("favorited").asBoolean()).isTrue();

    // 6. 评论
    Map<String, Object> commentBody = new HashMap<>();
    Map<String, Object> comment = new HashMap<>();
    comment.put("body", "e2e comment");
    commentBody.put("comment", comment);
    ResponseEntity<String> commentResp =
        rest.exchange(
            "/articles/" + slug + "/comments",
            HttpMethod.POST,
            new HttpEntity<>(commentBody, authHeaders()),
            String.class);
    assertThat(commentResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    JsonNode commentRoot = readJson(commentResp.getBody());
    assertThat(commentRoot.path("comment").path("body").asText()).isEqualTo("e2e comment");
  }

  @Test
  void create_article_without_tagList_should_not_500() {
    // 回归：tagList 是可选字段，缺省时不应 NPE（曾返回 500）
    registerUser();

    Map<String, Object> articleBody = new HashMap<>();
    Map<String, Object> article = new HashMap<>();
    article.put("title", "无标签文章 " + username);
    article.put("description", "no tagList");
    article.put("body", "body");
    articleBody.put("article", article);

    ResponseEntity<String> createResp =
        rest.exchange(
            "/articles",
            HttpMethod.POST,
            new HttpEntity<>(articleBody, authHeaders()),
            String.class);
    assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.OK);
    JsonNode root = readJson(createResp.getBody());
    assertThat(root.path("article").path("tagList").isArray()).isTrue();
  }

  @Test
  void invalid_pagination_params_fall_back_to_defaults_not_500() {
    ResponseEntity<String> resp = rest.getForEntity("/articles?limit=-5&offset=-100", String.class);
    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    JsonNode root = readJson(resp.getBody());
    assertThat(root.path("articles").isArray()).isTrue();
  }

  private void registerUser() {
    Map<String, Object> user = new HashMap<>();
    user.put("username", username);
    user.put("email", email);
    user.put("password", password);
    Map<String, Object> body = new HashMap<>();
    body.put("user", user);

    ResponseEntity<String> registerResp =
        rest.postForEntity("/users", new HttpEntity<>(body), String.class);
    assertThat(registerResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    JsonNode registerRoot = readJson(registerResp.getBody());
    token = registerRoot.path("user").path("token").asText();
    assertThat(token).isNotBlank();
  }

  private JsonNode readJson(String body) {
    try {
      return mapper.readTree(body);
    } catch (Exception e) {
      throw new RuntimeException("无法解析响应 JSON: " + body, e);
    }
  }
}

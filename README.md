# ![RealWorld Example App using Kotlin and Spring](example-logo.png)

[![Actions](https://github.com/gothinkster/spring-boot-realworld-example-app/workflows/Java%20CI/badge.svg)](https://github.com/gothinkster/spring-boot-realworld-example-app/actions)

> ### Spring boot + MyBatis codebase containing real world examples (CRUD, auth, advanced patterns, etc) that adheres to the [RealWorld](https://github.com/gothinkster/realworld-example-apps) spec and API.

This codebase was created to demonstrate a fully fledged full-stack application built with Spring boot + Mybatis including CRUD operations, authentication, routing, pagination, and more.

For more information on how to this works with other frontends/backends, head over to the [RealWorld](https://github.com/gothinkster/realworld) repo.

# *NEW* GraphQL Support  

Following some DDD principles. REST or GraphQL is just a kind of adapter. And the domain layer will be consistent all the time. So this repository implement GraphQL and REST at the same time.

The GraphQL schema is https://github.com/gothinkster/spring-boot-realworld-example-app/blob/master/src/main/resources/schema/schema.graphqls and the visualization looks like below.

![](graphql-schema.png)

And this implementation is using [dgs-framework](https://github.com/Netflix/dgs-framework) which is a quite new java graphql server framework.
# How it works

The application uses Spring Boot (Web, Mybatis).

* Use the idea of Domain Driven Design to separate the business term and infrastructure term.
* Use MyBatis to implement the [Data Mapper](https://martinfowler.com/eaaCatalog/dataMapper.html) pattern for persistence.
* Use [CQRS](https://martinfowler.com/bliki/CQRS.html) pattern to separate the read model and write model.

And the code is organized as this:

1. `api` is the web layer implemented by Spring MVC
2. `core` is the business model including entities and services
3. `application` is the high-level services for querying the data transfer objects
4. `infrastructure`  contains all the implementation classes as the technique details

# Security

Integration with Spring Security and add other filter for jwt token process.

The secret key is stored in `application.properties`.

# Database

It uses a ~~H2 in-memory database~~ sqlite database (for easy local test without losing test data after every restart), can be changed easily in the `application.properties` for any other database.

# Getting started

You'll need Java 11 installed.

    ./gradlew bootRun

To test that it works, open a browser tab at http://localhost:8080/tags .  
Alternatively, you can run

    curl http://localhost:8080/tags

# Try it out with [Docker](https://www.docker.com/)

You'll need Docker installed.
	
    ./gradlew bootBuildImage --imageName spring-boot-realworld-example-app
    docker run -p 8081:8080 spring-boot-realworld-example-app

# Try it out with a RealWorld frontend

The entry point address of the backend API is at http://localhost:8080, **not** http://localhost:8080/api as some of the frontend documentation suggests.

# Run test

The repository contains a lot of test cases to cover both api test and repository test.

    ./gradlew test

# Code format

Use spotless for code format.

    ./gradlew spotlessJavaApply

# Help

Please fork and PR to improve the project.

---

## 测试与质量工程（本分支改造，测试/质量方向实习项目）

本分支在原仓库基础上补充了完整质量链路：E2E 冒烟 → 覆盖率门禁 → CI → 性能压测。

### 1. E2E 全链路冒烟测试

- 新增 `src/test/java/io/spring/e2e/ApiE2eSmokeTest.java`：真实启动应用（随机端口）+ TestRestTemplate，
  覆盖「注册 → 登录 → 发文 → 详情 → 点赞 → 评论」全链路，以及非法分页参数兜底。
- 通过 E2E 发现并修复缺陷：`POST /articles` 请求体不传 `tagList` 时，`new HashSet<>(null)` 触发 NPE 返回 500；
  修复为 DTO 默认空列表 + 构造器空值保护（`NewArticleParam` / `Article`），并新增回归测试。
- 与 Vue 前端官方 Playwright E2E 套件联调时，反查出并修复 3 个后端缺陷：
  ① 注册强制写默认头像违反 null 语义（`UserService` 不再注入默认头像）；
  ② `User.update`/`UserMapper.xml` 无法清空 bio/image（改为允许空串）；
  ③ 更新文章接口不支持 `tagList`，编辑无法清空标签（`UpdateArticleParam`/`Article.update`/
  `MyBatisArticleRepository`/`ArticleMapper` 补齐标签替换）。详见前端仓库 `docs/qa-report.md`。

### 2. 覆盖率门禁（JaCoCo）

- `build.gradle` 接入 JaCoCo；排除自动生成的 GraphQL 代码后：行覆盖率约 88%、分支覆盖率约 27%。
- `jacocoTestCoverageVerification` 强制：行覆盖 ≥ 80%、分支覆盖 ≥ 20%，`gradlew check` 自动执行。
- 报告生成：`./gradlew jacocoTestReport` → `build/reports/jacoco/test/html/index.html`。

### 3. CI 增强

- `.github/workflows/gradle.yml` 由 `clean test` 增强为 `clean test jacocoTestReport jacocoTestCoverageVerification`，
  并上传 JaCoCo 覆盖率报告 artifact。

### 4. 性能压测（Locust）

- 新增 `loadtest/locustfile.py`：混合真实用户流量（注册 / 浏览 / 发文），用法见文件头注释。
- 基线（20-30 并发）：读接口全部 0 失败（文章列表 p50≈10ms、标签 p50≈3ms、当前用户 p50≈6ms）；
  写接口（发布文章）在 SQLite 下偶发 500（0.3%~0.7%）。
- 定位结论：`org.sqlite.SQLiteException: [SQLITE_BUSY] database is locked`，SQLite 为单写者模型，
  多连接并发写 `article_tags` 时锁竞争；`busy_timeout` 缓解有限。
  压测/高并发建议切换 MySQL（改 `application.properties` 数据源即可，Flyway 迁移脚本通用）。

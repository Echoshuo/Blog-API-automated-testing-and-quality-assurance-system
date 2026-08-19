"""RealWorld API 负载压测场景（测试/质量方向改造产物）

前置：先启动应用（Java 11+）
    ./gradlew bootRun

本地冒烟压测（无 Web UI，20 并发 60 秒）：
    locust -f loadtest/locustfile.py --host http://localhost:8080 \
        --headless -u 20 -r 2 -t 60s

带 Web 压测面板：
    locust -f loadtest/locustfile.py --host http://localhost:8080

输出 CSV 指标：
    locust ... --csv loadtest/reports/realworld-baseline
"""

import random
import string
import uuid

from locust import HttpUser, between, task


def random_suffix(length: int = 8) -> str:
    return "".join(random.choices(string.ascii_lowercase + string.digits, k=length))


class RealWorldUser(HttpUser):
    """混合真实用户流量：注册 -> 登录 -> 浏览 -> 发文"""

    wait_time = between(0.5, 2.0)

    def on_start(self):
        self.username = f"load_{random_suffix()}"
        self.email = f"{self.username}@example.com"
        self.password = "locust123"
        self.token = None
        self.headers = {}
        self.article_seq = 0

        register_body = {
            "user": {
                "username": self.username,
                "email": self.email,
                "password": self.password,
            }
        }
        with self.client.post("/users", json=register_body, name="注册", catch_response=True) as resp:
            if resp.status_code not in (200, 201):
                resp.failure(f"register failed: {resp.status_code}")
                return
            self.token = resp.json().get("user", {}).get("token")
            self.headers = {"Authorization": f"Token {self.token}"}

    @task(4)
    def list_articles(self):
        self.client.get("/articles?limit=20&offset=0", name="文章列表")

    @task(2)
    def get_tags(self):
        self.client.get("/tags", name="标签列表")

    @task(2)
    def current_user(self):
        if self.token:
            self.client.get("/user", headers=self.headers, name="当前用户")

    @task(2)
    def create_article(self):
        if not self.token:
            return
        self.article_seq += 1
        body = {
            "article": {
                "title": f"压测文章-{self.username}-{self.article_seq}-{uuid.uuid4().hex[:6]}",
                "description": "locust load test",
                "body": "这是一个用于性能基线测试的文章正文。",
                "tagList": ["locust", "loadtest"],
            }
        }
        self.client.post("/articles", json=body, headers=self.headers, name="发布文章")

    @task(1)
    def article_detail(self):
        with self.client.get(
            "/articles?limit=5", name="文章列表(取详情slug)", catch_response=True
        ) as resp:
            if resp.status_code != 200:
                resp.failure(f"list failed: {resp.status_code}")
                return
            articles = resp.json().get("articles") or []
            if articles:
                self.client.get(
                    f"/articles/{articles[0].get('slug')}", name="文章详情"
                )

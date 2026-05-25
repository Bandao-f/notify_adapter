# API 通知系统设计与实现

这是一个用 **Java 8** 实现的内部 HTTP API 通知服务 MVP。业务系统把“需要通知外部供应商 API”的请求提交给本服务，本服务负责先持久化、再异步投递、失败重试、死信记录和状态查询。

我没有把它做成完整生产平台，而是刻意收敛成一个能表达核心可靠性链路的最小实现。这样更符合本作业重点：展示工程边界、可靠性判断和复杂度取舍。

## 快速运行

本项目无 Maven / Gradle / Spring 依赖，Java 8 可直接编译运行。

```bash
./scripts/test.sh
./scripts/run.sh
```

默认服务地址：

```text
http://127.0.0.1:8080
```

也可以指定端口和数据文件：

```bash
PORT=9090 DATA_FILE=./data/dev-notifications.json ./scripts/run.sh
```

## API 示例

健康检查：

```bash
curl http://127.0.0.1:8080/health
```

提交通知：

```bash
curl -X POST http://127.0.0.1:8080/notifications \
  -H 'Content-Type: application/json' \
  -d '{
    "idempotency_key": "order-paid-10001",
    "target_url": "https://example.com/webhook",
    "method": "POST",
    "headers": {
      "Authorization": "Bearer demo-token"
    },
    "body": {
      "event": "ORDER_PAID",
      "order_id": "10001"
    },
    "max_attempts": 8
  }'
```

查询通知：

```bash
curl http://127.0.0.1:8080/notifications/{notification_id}
```

查看最近通知：

```bash
curl http://127.0.0.1:8080/notifications
```

## 我对问题的理解

多个内部业务系统会在关键事件发生时调用外部供应商 API，例如广告注册回传、CRM 状态更新、库存变更。供应商的 URL、Header、Body 格式各不相同，且外部 API 的稳定性、响应时间、错误语义都不受内部业务系统控制。

所以这个服务的价值不是“同步帮业务系统调用一下 HTTP”，而是把外部不稳定性从业务主流程中隔离出来：

- 业务系统提交任务后即可返回，不阻塞注册、支付、下单等主链路。
- 通知任务先持久化，避免进程崩溃或外部失败导致通知丢失。
- 后台 Worker 尽力投递，对可恢复失败做重试。
- 长期失败进入死信，保留人工处理和后续补偿入口。

## 系统边界

### 本系统解决的问题

- 接收业务系统提交的通知请求。
- 校验目标 URL、HTTP Method、Header、Body、最大重试次数。
- 持久化通知任务，作为 durable queue。
- 异步投递外部 HTTP(S) API。
- 提供至少一次投递语义。
- 对网络错误、HTTP 408 / 425 / 429 / 5xx 做重试。
- 对大多数 4xx 直接失败，避免无意义重试。
- 支持提交幂等键，避免业务系统重试提交产生多条通知。
- 记录每次投递尝试，便于排查。
- 提供状态查询和最近任务列表。

### 本系统明确不解决的问题

- 不解析供应商业务响应体。题目说明业务系统不关心外部 API 返回值，第一版只判断 HTTP 传输是否成功。
- 不提供供应商配置中心或模板 DSL。第一版由业务系统提交完整 URL、Header、Body，避免把通知服务膨胀成集成平台。
- 不承诺 exactly-once。外部 HTTP 调用存在“对方已处理但响应丢失”的不确定性，本系统无法端到端保证只调用一次。
- 不实现完整权限、多租户、审计后台、告警系统。这些是生产化能力，但不是本题核心可靠投递链路。
- 不引入 Kafka / RabbitMQ / Redis。作业 MVP 用文件持久化队列表达核心思路，降低本地运行成本。

## 整体架构

```text
业务系统
  |
  | POST /notifications
  v
Notification API
  |
  | 持久化任务
  v
File durable queue
  |
  | 后台 Worker 扫描 due task
  v
HTTP Dispatcher
  |
  | 调用外部 HTTP(S) API
  v
外部供应商系统
```

核心代码：

- `NotifyHttpServer`：内置 HTTP API，提供创建、查询、列表和健康检查。
- `FileNotificationStore`：文件持久化任务队列，用 JSON snapshot 保存状态。
- `DeliveryWorker`：后台扫描可投递任务并执行投递。
- `HttpDispatcher`：通过 `HttpURLConnection` 调用外部 API。
- `NotificationValidator`：输入校验和请求规范化。
- `SimpleJson`：为了避免外部依赖，实现了最小 JSON 解析/序列化能力。

## 数据模型

### Notification

- `id`：通知任务 ID。
- `idempotency_key`：业务侧提交幂等键。
- `method` / `target_url` / `headers` / `body`：外部 HTTP 请求描述。
- `status`：`PENDING`、`PROCESSING`、`RETRY`、`DELIVERED`、`FAILED`、`DEAD_LETTER`。
- `attempts` / `max_attempts`：已尝试次数和最大尝试次数。
- `next_attempt_at`：下一次可投递时间。
- `last_error` / `response_status`：最后一次失败信息。
- `delivery_attempts`：每次投递尝试的审计记录。

## 可靠性与失败处理

### 投递语义

本系统选择 **至少一次（at-least-once）**。

原因：

- 通知不能轻易丢失，至少一次比至多一次更符合业务通知场景。
- HTTP 外部调用无法可靠实现端到端 exactly-once。
- 如果请求超时但供应商已经处理，本服务只能重试。因此需要业务事件或供应商接口支持幂等。

### 成功与失败判断

- `2xx`：认为投递成功，状态变为 `DELIVERED`。
- `408`、`425`、`429`、`5xx`、网络异常：认为可恢复，进入 `RETRY`。
- 其他 `4xx`：认为请求大概率有问题，进入 `FAILED`。
- 超过最大重试次数：进入 `DEAD_LETTER`。

### 重试策略

MVP 使用指数退避 + 少量随机抖动：

```text
delay = min(300s, 2 ^ attempts seconds) + jitter
```

这样可以避免供应商恢复时大量任务同时重试造成冲击。

### 外部系统长期不可用

如果外部系统长期不可用，任务会一直按退避策略重试直到达到 `max_attempts`。随后状态变为 `DEAD_LETTER`。生产环境中应配合告警、供应商维度错误率监控和人工重放能力。

我没有选择无限重试，因为无限重试会污染队列，也会掩盖配置错误、鉴权错误和供应商长期故障。

## 关键工程决策与取舍

### 先持久化再投递

业务系统提交通知后，本服务先写入持久化队列，再返回 `202 Accepted`。这样外部供应商慢、失败或 Worker 重启，都不会让通知任务直接丢失。

### 不同步调用外部 API

同步调用会把外部系统的不稳定传导到内部业务主流程。通知属于事件后动作，不应该阻塞核心交易链路。

### 第一版不用 MQ

Kafka / RabbitMQ 是更生产化的队列方案，但对作业 MVP 来说会增加部署和理解成本。我选择文件持久化队列，是为了让面试官可以直接运行，同时看到“持久化 + Worker + 重试 + 死信”的核心链路。

替代方案：

- PostgreSQL/MySQL 任务表：适合第一版生产系统，配合行锁或状态抢占。
- Redis Stream：部署较轻，但要认真设计持久化和消费确认。
- RabbitMQ：适合可靠任务队列、ack、死信和延迟重试。
- Kafka：适合高吞吐事件流，但对本 MVP 过重。

### 不承诺 exactly-once

HTTP 通知存在典型不确定场景：

```text
本服务发出请求 -> 外部系统处理成功 -> 响应在网络中丢失
```

此时本服务看到的是超时，无法确认对方是否处理成功。强行承诺 exactly-once 不真实。更合理的是至少一次投递，并要求业务事件或供应商接口具备幂等能力。

### 4xx 默认不重试

多数 4xx 是参数、鉴权、路径或权限问题，重试通常不会恢复。对 4xx 盲目重试只会浪费资源，所以第一版直接标记 `FAILED`，由调用方修正后重新提交。

## 测试

运行：

```bash
./scripts/test.sh
```

当前测试覆盖：

- 成功投递到本地 mock supplier。
- 幂等键重复提交返回同一通知任务。
- 503 可重试失败进入 `RETRY` 并设置下一次投递时间。

## 当前实现限制

- 文件持久化队列适合 MVP，不适合高并发生产环境。
- Store 使用进程内锁，暂不支持多进程同时消费同一个数据文件。
- 没有请求方鉴权。
- 没有供应商级别限流、熔断、隔离队列。
- 没有死信重放 API 和管理后台。
- Header 中的密钥没有加密存储。
- `SimpleJson` 只覆盖本作业需要的 JSON 能力，不应替代生产 JSON 库。

## 未来演进

如果这是第一版系统，未来流量或复杂度增长时，我会按以下路径演进：

- 存储切到 PostgreSQL/MySQL，用行锁、状态抢占或 `SKIP LOCKED` 支持多 Worker。
- 引入 RabbitMQ 或 Kafka，将投递任务从 API 服务中解耦。
- 增加供应商配置中心，支持 Header/Body 模板、签名、鉴权、限流策略。
- 增加供应商维度熔断和限速，避免某个供应商故障拖垮全部 Worker。
- 增加死信重放、暂停供应商、人工修正后重试等运维 API。
- 增加指标和告警：成功率、重试量、死信量、投递延迟、供应商错误率。
- 增加请求方鉴权、敏感 Header 加密、审计日志。
- 对大流量场景做分片、批量扫描、优先级队列和多租户隔离。


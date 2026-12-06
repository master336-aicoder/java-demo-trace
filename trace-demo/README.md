# trace-demo · 一个零依赖的迷你链路追踪 SDK

用**纯 JDK 21**（`javac` / `java` / `jar`，不需要 Maven）实现链路追踪的核心机制，用来把博客里的原理跑给你看。整个 SDK 零依赖；只有 javaagent 需要 Byte Buddy 1.18.11。

## 一键运行

```bash
cd trace-demo
bash build.sh 2>&1 | tee verify.log
echo "BUILD_EXIT=${PIPESTATUS[0]}"
```

`build.sh` 共 10 步：探测 JDK → 下载/复用 Byte Buddy → 编译 SDK（23 个源文件）→ 编译 agent → 打自包含 `trace-agent.jar` → 依次运行 5 个 Demo → 列产物。全部命令见博客第 11 节。

## 模块职责

| 包 | 关键类 | 对应的真实产品机制 |
| --- | --- | --- |
| `core` | `Ids` | W3C 128-bit 随机 id vs SkyWalking `GlobalIdGenerator` 三段式 id |
| `core` | `SpanContext` / `Span` / `SpanKind` | OTel Span 数据模型；区分「留在本地的 span」与「跨进程流动的 context」 |
| `core` | `Tracer` / `Scope` / `GlobalTracer` | `ContextManager`（SkyWalking）/ `GlobalOpenTelemetry`；ThreadLocal 栈、head-based 采样、Scope 恢复 |
| `propagation` | `Carrier` / `Propagator` | `TextMapPropagator`；HTTP header / MQ headers 的 inject/extract 抽象 |
| `propagation` | `W3CPropagator` | `traceparent` + `tracestate`，版本位、flags、全 0 校验、未来版本兼容 |
| `propagation` | `B3Propagator` | Zipkin B3 multi / single；64 位 id 左补零；**无 tracestate** |
| `propagation` | `Sw8Context` / `Sw8Codec` | SkyWalking `sw8` 8 段（Base64 + segment id + span 序号 + 服务/实例/端点/对端）；有损 W3C 桥接 |
| `async` | `TracingExecutorService` | `RunnableWrapper` / `Context.taskWrapping`；提交时捕获、执行时附着、结束时清理 |
| `export` | `Exporters` / `ExportFormats` | NDJSON sink；OTLP/JSON、Zipkin v2、SkyWalking Segment 三种线格式 |
| `agent` | `TraceAgent` / `MethodAdvice` | `premain` → `Instrumentation` → `ClassFileTransformer` → Byte Buddy Advice 内联 |
| `demo` | 5 个 Demo + `TestRunner` | 43 条自研断言，无 JUnit 依赖 |

## 5 个 Demo

| 运行命令 | 演示内容 |
| --- | --- |
| `java -cp build/classes com.example.trace.demo.TestRunner` | 43 条断言：ID、上下文、三种传播、Tracer/采样、异步、导出格式 |
| `java -cp build/classes com.example.trace.demo.ManualDemo` | 手动埋点三层嵌套 + 线程池上下文传递 |
| `java -cp build/classes com.example.trace.demo.PropagationDemo` | W3C / B3 / sw8 编解码 + **真实 TCP 跨进程 HTTP 传播** |
| `java -cp build/classes com.example.trace.demo.ProductCompareDemo` | 同一条链导出成三种产品格式，写到 `build/formats/` |
| `java -javaagent:build/trace-agent.jar -cp build/classes com.example.trace.demo.AgentDemo` | `BusinessService` 源码零埋点，运行时被字节码增强生成 4 个 span |

## 已知简化（重要，避免把教学实现当成生产结论）

1. **同步导出**：`SpanExporter` 在 `Span.end()` 里直接写，保证输出可断言。真实实现必须是有界队列 + 后台批量线程 + 失败重试上限，绝不在业务线程做网络 IO。
2. **Scope 语义合并**：示例的 `Scope.close()` 同时结束 span。真实 OTel / SkyWalking 把 `makeCurrent()` 与 `span.end()` 分离，因为异步场景里 span 生命周期长于 scope。
3. **采样只做 head-based**：真实还需要 tail-based、一致性采样（`tracestate`）、速率限制与动态配置。
4. **agent 只增强一个类**：没有插件发现、`WitnessClass` 版本判定、插件 ClassLoader 隔离、`ClassMatch` DSL、动态配置。
5. **sw8 → W3C 桥接是有损哈希**：真实混合部署用专用 propagator 或直接统一 OTLP，不会把结构化 id 哈希成 hex。
6. **三种导出格式是形态示意**：不是完整的 OTLP / Zipkin v2 / SkyWalking 协议实现，缺少很多必需字段（如 OTLP 的 `Resource` 完整属性、Zipkin 的 `shared`/`annotations`、SkyWalking 的 `SegmentRef`）。
7. **跨进程用裸 TCP 手写 HTTP**：目的是让 header 完全可见，不是生产 HTTP 客户端的用法。
8. **无时钟校正、无 Cardinality 管控、无 header 白名单**：生产必须处理客户端时间戳不可信、高基数 tag、以及 `traceparent` 伪造注入。

## 产物

```text
build/classes/                 编译后的 class
build/trace-agent.jar          自包含 javaagent（含 Byte Buddy 类）
build/formats/otlp.json
build/formats/zipkin-v2.json
build/formats/skywalking-segments.json
build/test-spans.ndjson
```

清理后重跑：`rm -rf build && bash build.sh`。

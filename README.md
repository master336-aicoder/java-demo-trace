# java-demo-trace · 链路追踪原理与产品差异

> 一篇**有深度的技术博客** + 一个**零依赖、可真实编译运行**的 Java 21 链路追踪示例工程。
> 本地 Windows Git Bash 与麒麟 V10 SP3 验证服务器（192.168.1.11，OpenJDK 21.0.2）双环境 `bash build.sh` 均 `BUILD_EXIT=0`。

仓库地址：`https://pa.master336.cn:3080/share/java-demo-trace.git`

---

## 1. 这个仓库里有什么

| 内容 | 路径 |
| --- | --- |
| 深度技术博客（13 章 + 附录，含核心代码逐段讲解、**第 11 节完整命令清单**） | [`链路追踪原理与产品差异-深度技术博客.md`](./链路追踪原理与产品差异-深度技术博客.md) |
| 可运行示例工程（`bash build.sh` 一键跑通） | [`trace-demo/`](./trace-demo/) |
| 原始验证输出（本地 / 服务器 / 字节码） | [`docs/verification/`](./docs/verification/) |

博客覆盖：Span 与 TraceSegment 数据模型、W3C `traceparent` / B3 / SkyWalking `sw8` 逐字节拆解、`javaagent` + Byte Buddy Advice 字节码内联、跨线程上下文、采样一致性、TraceId 设计、Collector/OAP 流式分析与存储模型，以及 **OpenTelemetry / Zipkin / Jaeger / SkyWalking / Pinpoint / CAT / 商业 APM** 的多维差异矩阵与选型建议。

## 2. 环境要求

| 项 | 实测值 |
| --- | --- |
| JDK | **21**（本地 Java(TM) SE 21.0.2；服务器 OpenJDK 21.0.2） |
| 构建 | **只要 `javac` / `java` / `jar`**，不需要 Maven / Gradle |
| 外部依赖 | 仅 javaagent 需要 **Byte Buddy 1.18.11**，`build.sh` 会从 Maven Central 自动下载到 `lib/` |
| 网络 | 首次运行需能访问 Maven Central；离线可预先放好 `lib/byte-buddy-1.18.11.jar` |
| OS | Windows (Git Bash) / Linux 均可；`build.sh` 自动处理 `;` 与 `:` 的 classpath 差异 |

## 3. 快速开始

```bash
git clone https://pa.master336.cn:3080/share/java-demo-trace.git
cd java-demo-trace/trace-demo
bash build.sh 2>&1 | tee verify.log
echo "BUILD_EXIT=${PIPESTATUS[0]}"
```

期望结尾：

```
========== ALL CHECKS PASSED ==========
```

**全部编译与运行命令**（环境自检、分步编译、5 个 Demo、字节码 dump + `javap` 对比、判据表、清理复现）集中在**博客第 11 节「完整命令清单」**，与 `trace-demo/build.sh` 一一对应。

## 4. 目录结构

```
.
├── README.md
├── 链路追踪原理与产品差异-深度技术博客.md   # 13 章，第 11 节为完整命令清单
├── docs/verification/
│   ├── trace-build-local.txt        # Windows Git Bash 全量输出
│   ├── trace-build-server.txt       # 麒麟 V10 SP3 全量输出（BUILD_EXIT=0）
│   └── trace-bytecode-evidence.txt  # 原始/增强字节码 javap 对比
├── trace-demo/
│   ├── build.sh                     # 一键编译 + 运行全部 Demo
│   ├── README.md                    # 示例工程说明与「已知简化」
│   └── src/main/java/com/example/trace/
│       ├── core/       Ids, SpanContext, Span, SpanKind, Scope, Tracer, GlobalTracer
│       ├── propagation/ Carrier, Propagator, W3C, B3, Sw8Context, Sw8Codec
│       ├── async/      TracingExecutorService (ContextRunnable / ContextCallable)
│       ├── export/     SpanExporter, Exporters, ExportFormats (OTLP/Zipkin/SW 三格式)
│       ├── agent/      TraceAgent, MethodAdvice (Byte Buddy)
│       └── demo/       ManualDemo, PropagationDemo, ProductCompareDemo, AgentDemo,
│                       BusinessService, TestRunner
├── .gitignore          # 排除 build/、lib/*.jar、日志、IDE、本地密钥文件
└── .gitattributes      # 锁定 *.sh 跨平台 LF
```

## 5. 实测结论（双环境）

| 检查 | 结果 |
| --- | --- |
| `bash build.sh` | `BUILD_EXIT=0`，23 个 SDK 源文件 + 2 个 agent 源文件（共 25 个）依次编译通过，`ALL CHECKS PASSED` |
| `TestRunner` | **43/43 断言**（ID / 上下文 / W3C / B3 / sw8 / Tracer / 采样 / 异步 / 导出格式） |
| `PropagationDemo` | **20/20 检查**；`traceparent`、`b3`、`sw8` 真实编解码；真实 TCP 跨进程同 `traceId`，`server.parentSpanId == client.spanId` |
| `ManualDemo` | 嵌套 span + 线程池上下文传递，`async parent is root = true` |
| `ProductCompareDemo` | OTLP/JSON、Zipkin v2、SkyWalking segment 三种格式落盘 `build/formats/` |
| `AgentDemo` | `BusinessService` **源码零埋点**，javaagent 运行时生成 4 个 span，`instrumented=true` |
| 字节码证据 | `javap` 显示增强后 `doOrder` 头部插入 `GlobalTracer.get`/`startSpan`、尾部插入 `Span.end()`，并生成 `Throwable` 异常表 |

> 测试过程中发现并固化了一个**真实产品差异**：B3 协议没有 `tracestate` 字段，跨系统传播会丢失厂商状态；示例把它变成了一条专门的断言，博客 §3.4 / §9.3 有完整分析。

## 6. 快速了解产品差异

| 产品 | 定位 | 传播协议 | 数据模型 | 最突出的特点 |
| --- | --- | --- | --- | --- |
| OpenTelemetry | 规范 + SDK + Collector | W3C（默认） | OTLP Span | 避免厂商锁定，不负责存储 |
| Zipkin | 轻量 tracing 后端 | B3 | Span | 最轻，只解决「看一条链」 |
| Jaeger | tracing + 依赖图 | Jaeger/W3C/B3 | Span | K8s 原生、依赖图 job |
| **SkyWalking** | **APM 全栈平台** | **`sw8` / W3C / OTLP** | **TraceSegment** | 无侵入插件生态、OAL 流式聚合、拓扑/指标/告警/eBPF |
| Pinpoint | 大规模 APM | 自有 | Span + 深调用栈 | 方法级栈，依赖 HBase |
| CAT | 实时报表 | 自有 | 消息树 | 国内实时报表场景 |
| 商业 APM | 托管一体化 | 私有 + W3C | Span + 指标 | 运维成本最低，数据出域 |

完整对比矩阵（12 个维度 × 7 类产品）见博客 §9.1。

## 7. 约定

- 仓库**不含任何 API Key、服务器密码或连接脚本**；示例只做本机计算、本地 TCP 调用与公开 Maven Central 下载。
- `build/`、`lib/*.jar`、`*.class`、`*.log` 不入库；`.gitattributes` 保证 `build.sh` 在跨平台检出时保持 LF。
- 示例是**教学实现**，与生产 APM 的差异（同步导出、Scope 语义、插件隔离、采样策略等）在 `trace-demo/README.md` 的「已知简化」中逐条列明，不把简化当成产品结论。
- 博客里标注「完整」的源码块与仓库文件逐字一致；其余为带说明的节选。

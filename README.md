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

---

# 关于作者

> 源码猿（master336）—— 一个把「踩过的坑」写成「别人脚下的路」的技术作者。

## 一句话介绍

**源码猿（master336）**，现就职于**某公司**，担任**高级技术架构师 / 产品售前专家**（腾讯云开发者社区认证）。长期深耕 Java 后端与分布式架构，近年将主要精力投向 **AI Agent、大模型私有化部署与工程化落地**，坚持用「能跑通、可复现、讲原理」的标准写每一篇文章。

## 身份与平台

| 平台 | 主页 | 身份 / 荣誉 |
| --- | --- | --- |
| CSDN 博客 | [master336.blog.csdn.net](https://master336.blog.csdn.net) | 人工智能领域**新星创作者**，原力等级 **298**，累计获赞 **461** 次、评论 **86** 条 |
| 腾讯云开发者社区 | [cloud.tencent.com/developer/user/1558800](https://cloud.tencent.com/developer/user/1558800) | 认证作者 · 某公司｜高级技术架构师、产品售前专家 |

## 技术视野

作者的写作版图横跨「从底层到应用、从传统工程到 AI 原生」的完整链路：

- **后端与架构**：Java、Spring / SpringBoot / SpringCloud、微服务架构、Maven
- **数据与存储**：MySQL、Redis、PostgreSQL、Greenplum、GaussDB、ETL 与大数据处理
- **运维与基础设施**：Linux、Nginx、操作系统、网络协议（TCP/UDP、HTTP/HTTPS、OSI 七层模型）、RabbitMQ
- **前端与客户端**：JavaScript、CSS、Vue.js、HTML、Android、微信小程序
- **AI 与智能化**：机器学习、NLP、图像处理、数据分析、AIGC
- **AI 工程化（近期主线）**：AI Agent 架构与多智能体协同、Ollama / ComfyUI 私有大模型部署、MCP 协议、Skill 资产化、大模型评测与上下文召回

## 写作风格

不同于「Hello World 式」的速食教程，作者的文章有三个鲜明特点：

1. **讲透原理** —— 不满足于告诉你「怎么做」，更在意解释「为什么这么做」；
2. **给出可落地的工程** —— 完整目录结构、核心代码、硬件选型、避坑清单，拿来就能改；
3. **有数据、有出处** —— 明确区分哪些是实测、哪些是预测、哪些不可横向比较，拒绝拍脑袋结论。

近期在腾讯云开发者社区连续产出《用 CodeArts 把一个自托管云相册真正做完》《Ollama 私有大模型部署与生态配置完全指南》《从零构建 AI Agent：一份写给工程师的深度开发指南》《一次讲透 HTTP 与 HTTPS》等长文，几乎保持日更节奏。

## 联系方式

- CSDN：[https://master336.blog.csdn.net](https://master336.blog.csdn.net)
- 腾讯云开发者社区：[https://cloud.tencent.com/developer/user/1558800](https://cloud.tencent.com/developer/user/1558800)

---

## ☕ 支持作者

看到这里，说明你已经陪我读到了文章的最后。

如果这些文字曾经帮你**少踩一个坑、少熬一个夜、少走一次弯路**，那它就是有价值的。写作这件事，靠的不只是兴趣，还有一台够用的机器、几个付费的实验环境、以及愿意花在查证与实测上的时间。

**你的每一份支持，都会变成下一篇文章里的一个真实实验、一次更深入的拆解。**

> 不用有压力 —— 一杯咖啡的钱，就足够让我开心很久。
> 当然，一个点赞、一条评论、一次转发，同样是最好的鼓励。

### 打赏渠道

<div align="center">

| 微信支付 | 支付宝 |
| :---: | :---: |
| ![微信支付二维码](images/wx.png) | ![支付宝二维码](images/zfb.jpg) |
| *推荐使用微信支付* | *支持信用卡 / 花呗付款* |

</div>

### 不打烊的支持方式

如果不方便打赏，下面这些同样珍贵：

- 👍 **点赞** —— 让更多人看到这篇内容
- ⭐ **收藏** —— 下次要用时能第一时间找到
- 💬 **评论** —— 你的问题常常是下一篇选题的起点
- 🔗 **转发** —— 把有用的东西分享给需要的朋友

感谢每一位读到这里的人。我们下篇文章见。

---

*Made with ❤️ by 源码猿（master336）*

-- =============================================================================
-- 题库重写：id=8 ->「网络协议」
--
-- 内容来源：全部为本次原创撰写，考点范围参考 2024-2026 年面经高频分布，未搬运任何博客/公众号/电子书原文
-- 覆盖：TCP/IP、网络分层、网络层排障、HTTP、HTTPS 与安全、DNS 与 CDN、实时通信、负载均衡与网关
-- 题目：35 道，question id 固定占用 441-475
--
-- 幂等：可重复执行。先删本库链接与本库区间，再按「已无其他题库引用」清掉原占位题，最后重建。
-- 注意：ES 同步任务的 @Component 默认注释，导入后需手动全量灌索引（见 README/记忆）。
-- =============================================================================

SET NAMES utf8mb4;

-- 1) 清理本库区间与链接
DELETE FROM `question_bank_question` WHERE `questionBankId` = 8;
DELETE FROM `question` WHERE `id` BETWEEN 441 AND 475;

-- 2) 原占位题：仅当它不再被任何题库引用时才删除
DELETE FROM `question`
WHERE `id` IN (8,10,39,40,41)
  AND NOT EXISTS (SELECT 1 FROM `question_bank_question` qb WHERE qb.`questionId` = `question`.`id`);

-- 3) 题库信息
INSERT INTO `question_bank` (`id`, `title`, `description`, `picture`, `userId`, `editTime`, `createTime`, `isDelete`)
VALUES (8, '网络协议', '计算机网络高频面试题：TCP/UDP、握手挥手、拥塞控制、HTTP/1.1-2-3、HTTPS/TLS、DNS 与 CDN、WebSocket/SSE，以及真实线上排障思路。', '/assets/icon-network.png', 0, NOW(), NOW(), 0)
ON DUPLICATE KEY UPDATE `title` = VALUES(`title`), `description` = VALUES(`description`),
                        `picture` = VALUES(`picture`), `editTime` = NOW(), `isDelete` = 0;

-- 4) 题目
INSERT INTO `question` (`id`, `title`, `content`, `tags`, `answer`, `priority`, `answerAnalysis`, `userId`, `createTime`, `updateTime`, `isDelete`)
VALUES
(441, 'TCP 和 UDP 怎么选', 'TCP 和 UDP 有什么区别？各自适合什么场景？', '["TCP/IP", "传输层", "基础"]', '区别不在"谁更快"，而在**可靠性由谁承担**：TCP 把它做进协议，UDP 把它交给你。

| | TCP | UDP |
|---|---|---|
| 连接 | 面向连接（三次握手） | 无连接，发之前不探测 |
| 交付 | 可靠、有序、不重复、不丢失（否则重传） | 尽力而为，可能丢、可能乱序 |
| 粒度 | 字节流，无消息边界（要自己拆包） | 数据报，一次 send 一个包 |
| 头部 | 20 字节起（带选项更长） | 8 字节 |
| 流控/拥塞 | 滑动窗口 + 拥塞控制 | 无，发多快对方接得住是你的事 |
| 传输效率 | 受重传和窗口影响，延迟抖动大 | 延迟低且稳定，丢包就丢了 |

**选 TCP**：数据不能错也不能少——HTTP/HTTPS、RPC、数据库连接、消息队列、文件传输、支付类。绝大多数业务系统。

**选 UDP**：三种情况。
1. **能容忍丢包但不能容忍延迟**：直播、音视频通话、游戏状态同步。丢一帧画面比卡 200ms 等重传好。
2. **要低延迟且报文小**：DNS 查询（响应超 512 字节/EDNS 上限时才转 TCP）、NTP。
3. **一对多广播/组播**：组播路由协议、服务发现。

**关键补充（这是加分点）**：现在"UDP 一定不可靠"这个印象已经过时了。QUIC（HTTP/3）在 UDP 之上用用户态代码重新实现了可靠传输、按流独立重传、拥塞控制和连接迁移，性能比 TCP 更好；WebRTC 则在 UDP 上做自己的丢包恢复（FEC 前向纠错 + NACK 重传 + jitter buffer）。所以准确的说法是：**UDP 提供了在应用层自定义可靠性策略的自由度**，代价是要自己写这些逻辑，并且要处理 NAT 穿透和 CPU 开销（内核旁路/DPDK 是另一条路）。

最后一个常被追问的点：TCP 的"面向字节流"意味着**没有消息边界**，所以任何自定义协议都要自己定义拆包规则（见对应条目）；而 UDP 每次 `recvfrom` 得到一个完整数据报，不会把两个包粘在一起，但超过 MTU 会在 IP 层分片，分片丢失整个数据报作废，所以 UDP 报文要控制在 MTU 内（内网一般 1472 字节可用）。', 1, '答题提纲：
- 本质差异：可靠性由协议承担还是由应用承担
- TCP 有序可靠、字节流无边界、有流控拥塞控制
- UDP 无连接、8 字节头、尽力而为、保留消息边界
- 选 TCP：数据不能丢（HTTP/RPC/DB/MQ）
- 选 UDP：容忍丢包但要求低延迟、报文小、组播
- QUIC/WebRTC 在 UDP 上自建可靠性，说明 UDP 是自由度不是缺陷

同主题高频追问：
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？
- TCP 的粘包和拆包是什么？怎么解决？', 1, NOW(), NOW(), 0),
(442, '为什么是三次握手', 'TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？', '["TCP/IP", "TCP", "连接管理"]', '**过程**（关键是每次交换了什么序号）：
```
客户端 → 服务端   SYN=1, seq=x                     [CLOSED → SYN_SENT]
服务端 → 客户端   SYN=1, ACK=1, seq=y, ack=x+1      [LISTEN → SYN_RCVD]
客户端 → 服务端   ACK=1, seq=x+1, ack=y+1           [SYN_SENT → ESTABLISHED，服务端同时 ESTABLISHED]
```
服务端在第二个包就把连接放进**半连接队列**（SYN queue），收到第三个 ACK 才移入**全连接队列**（accept queue），由 `accept()` 取走。

**为什么必须三次**——两个理由，第二个才是本质：

1. **双方都要确认自己的发送和接收能力可用**。两次握手时，服务端能确认"我发得到、客户端收得到、客户端发得到"，但**客户端无法确认服务端的接收能力**。三次刚好覆盖双向的收发验证。
2. **防止历史重复连接初始化**。客户端一个早先的 SYN 因为网络滞留迟到了，服务端收到后建立连接、等待数据，而客户端早已放弃。两次握手下这条僵尸连接就成立了，占用服务端资源；三次握手要求客户端再回一个 ACK，客户端对不认识的 SYN+ACK 直接回 RST，服务端就释放了。这是 RFC 793 明确写的理由。

**四次为什么可以但没必要**：把第二次的 SYN 和 ACK 拆开成"ACK"和"SYN"两个包，就是四次握手，语义等价。TCP 之所以合并，是因为 SYN 报文不携带数据也要占一个序号，合并能省一个 RTT 的往返和一次包处理。**但有一种情况必须四次**：服务端在收到 SYN 后就有大量数据要发，可以 ACK 单独先发（此时进入 ESTABLISHED 后立刻发数据），实现上不做这种优化。

**顺带三个高频追问**：
- **SYN 洪水**：攻击者只发第一个包不回应，塞满半连接队列，正常用户连不上。缓解：`tcp_syncookies=1`（半连接队列满时用源/目的/时间算 cookie 编码进 SYN-ACK 的序号，第三个包回来校验通过才建连接，牺牲了连接期间的部分序号特性）、调大 `tcp_max_syn_backlog`、缩短 `tcp_synack_retries`。
- **半连接/全连接队列溢出**是线上"偶发连接超时"最常见的原因，`netstat -s | grep -i "SYNs to LISTEN"` 和 `grep -i "times the listen queue of a socket overflowed"` 能直接看到累计次数；`somaxconn` 和 listen backlog 都要调（Java 的 `ServerSocket( port, backlog )`）。
- **HTTPS 之后建连成本更高**：TCP 1 RTT + TLS 1.2 再加 2 RTT（1.3 是 1 RTT），所以跨地域调用要谨慎——这是连接池和长连接存在的根本理由。', 1, '答题提纲：
- 三个包各自携带的 seq/ack，以及半连接→全连接队列的流转
- 理由一：双向收发能力都要确认
- 理由二（本质）：防止历史 SYN 建立僵尸连接
- 四次可以但把 ACK 和 SYN 拆开，合并省一个 RTT
- SYN 洪水打半连接队列，syncookies 是主要缓解
- 队列溢出是偶发连接超时的常见根因，要调 somaxconn/backlog

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？
- TCP 的粘包和拆包是什么？怎么解决？', 1, NOW(), NOW(), 0),
(443, '四次挥手与 TIME_WAIT', 'TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？', '["TCP/IP", "TCP", "连接管理"]', '**过程**（主动关闭方最后进入 TIME_WAIT）：
```
A → B   FIN=1, seq=u              [FIN_WAIT_1]
B → A   ACK=1, ack=u+1            [B: CLOSE_WAIT]      [A: FIN_WAIT_2]
B → A   FIN=1, ACK=1, seq=w       [B: LAST_ACK]
A → B   ACK=1, ack=w+1            [A: TIME_WAIT → 2MSL 后 CLOSED]  [B: CLOSED]
```

**为什么挥手要四次而握手可以三次**：握手时服务端可以把 ACK 和自己的 SYN 合并成一个包，因为"收到连接请求"和"我准备好通信"是同一个决策。挥手不行——收到 FIN 只表示**对方不再发数据了**，服务端可能还有数据没发完（半关闭状态），它只能先回 ACK，等自己数据发完再单独发 FIN。所以中间必然出现 CLOSE_WAIT 这个"我收到了、但我还没说完"的状态。

**TIME_WAIT 的两个作用**（这是核心考点）：
1. **保证最后一个 ACK 可达**。如果 ACK 丢了，B 会重发 FIN，A 必须还在 TIME_WAIT 才能重新回 ACK；否则 A 直接 CLOSED，B 就永远卡在 LAST_ACK。
2. **让本次连接的残留报文在网络中消亡**。2MSL（报文最大生存时间的两倍）之后，旧连接的包必然要么到达要么超时消失，不会串到新连接上（尤其防止序号被历史包污染）。Linux 上 MSL 取 30 秒，所以 TIME_WAIT 持续 **60 秒**。

**大量 TIME_WAIT 怎么办**（线上必考）：
- 先判断方向：**TIME_WAIT 在主动关闭方**。服务端大量 TIME_WAIT，通常是服务端在主动关连接（比如 HTTP 响应里带 `Connection: close`，或者连接池空闲回收配置不当）。
- 根治手段是**别频繁建连拆连**：用长连接 + 连接池（HTTP keep-alive、数据库/Redis 连接池），把主动关闭的一方改成客户端。
- 参数层面：`net.ipv4.ip_local_port_range` 扩大可用端口（TIME_WAIT 占着一个四元组），`net.ipv4.tcp_max_tw_buckets` 限制上限（超出直接销毁，属于兜底而非优化），`tcp_tw_reuse=1` + `tcp_timestamps=1` 允许把 TIME_WAIT 的连接复用于**新的出向连接**（客户端有效，服务端不能用 `tcp_tw_recycle`，且该参数在 4.12 内核已删除，因为它在 NAT 环境下会直接丢弃连接——这个坑一定要说）。
- 反过来，**大量 CLOSE_WAIT 是代码 bug**：说明本端收到对端 FIN 后没有调用 `close()`，典型是流/连接没关（HTTP 响应体没读完、数据库结果集没关、连接池泄漏）。排查方向是代码而不是内核参数。

补一个进阶追问："FIN_WAIT_2 会不会堆积？"——会。服务端发了 ACK 后一直等对端 FIN，靠 `tcp_fin_timeout`（默认 60 秒）超时回收；半关闭攻击（只发 FIN 不发 ACK 的变种）也是打在这个窗口上。', 2, '答题提纲：
- 四次是因为半关闭：收到 FIN 只代表对方不发了，自己可能还有数据
- TIME_WAIT 作用一：保证最后 ACK 可达（否则对端卡在 LAST_ACK）
- TIME_WAIT 作用二：2MSL 让残留报文消亡，Linux 是 60 秒
- TIME_WAIT 在主动关闭方，先定位是谁在关连接
- 根治靠长连接池；tcp_tw_reuse 只对客户端，tcp_tw_recycle 已删且 NAT 有害
- 大量 CLOSE_WAIT = 代码没关连接，不是内核参数问题

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？
- TCP 的粘包和拆包是什么？怎么解决？', 1, NOW(), NOW(), 0),
(444, '滑动窗口与拥塞控制', 'TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', '["TCP/IP", "TCP", "流控", "拥塞控制"]', '两套机制解决两个不同的问题，发送窗口取的是**两者的较小值**：`min(rwnd, cwnd)`。

**滑动窗口解决"接收方接得住吗"（流量控制）**
每个 ACK 报文头都带 `rwnd`（接收窗口），告诉对方"我的接收缓冲还剩多少，你最多可以再发这么多字节"。发送方维护一个可滑动区间：已发未确认的在窗口内，窗口左沿随新 ACK 右移。
- **零窗口**：接收方缓冲满，通告 rwnd=0，发送方停止发送并启动 **persist 定时器**，周期性发 1 字节的**窗口探测报文**（不能被忽略，因为接收方的窗口更新 ACK 可能丢失，否则死锁）。
- **糊涂窗口综合症（Silly Window Syndrome）**：接收方每次挤出几十字节就通告一个小窗口，发送方发一个极小的段，头部开销占比巨大、双方效率都极低。接收方侧解法是等窗口恢复到 MSS 或缓冲一半再通告（推荐）；发送方侧就是 Nagle。
- **窗口缩放**：TCP 头 rwnd 字段只有 16 位（最大 65535），高带宽高延迟链路（BDP 大）不够用，所以有 `window scaling` 选项（最多左移 14 位），握手时协商。

**拥塞控制解决"网络扛得住吗"**
四个阶段：
1. **慢启动**：cwnd 从约 10 个 MSS（Linux 的 `init_cwnd=10`）开始，每收到一个 ACK 加 1 个 MSS → **每个 RTT 翻倍**，指数增长。叫"慢"是相对一上来就发满窗口，其实增长很快。
2. **拥塞避免**：cwnd 达到阈值 `ssthresh` 后改为每个 RTT 只加 1 个 MSS（线性）。
3. **快重传**：收到 **3 个重复 ACK** 就立即重传丢失的段，不等 RTO 超时。因为重复 ACK 说明后面的包都到了、只有一个丢了，网络并不拥塞。
4. **快恢复**：快重传后 `ssthresh = cwnd/2`、`cwnd = ssthresh`（不是回到 1），因为丢一个包说明还有带宽但接近上限。

**关键区分**：**超时丢包**（RTO 到了还没 ACK）被认为网络严重拥塞 → `ssthresh=cwnd/2, cwnd=1`，重回慢启动；**重复 ACK 丢包** → 快重传 + 快恢复，cwnd 只减半。这个差别是"为什么 TCP 对随机丢包敏感而对乱序还好"的原因，也是高丢包无线网络上 TCP 表现差的根因。

**RTO 怎么算**：Jacobson/Kalili 算法，基于平滑 RTT（SRTT）和 RTT 方差（RTTV）：`RTO = SRTT + 4*RTTV`，下限 200ms（Linux），指数退避重传。Karn 算法规定**重传过的报文不用于 RTT 采样**（无法区分 ACK 是回给原包还是回给重传包），配合超时指数退避。

**实际影响**：一个 RTT 内能发的数据受 cwnd 限制，所以"带宽没用满"往往不是带宽问题而是窗口问题。跨洋链路传大文件要调 `tcp_wmem/rmem` 上限、开 BBR（Linux 4.9+，基于实测的带宽和 RTT 建模而不是靠丢包判断拥塞，在高带宽高延迟链路上吞吐能提升数倍），这也是"为什么现代服务用 BBR"的答案。', 2, '答题提纲：
- 发送窗口 = min(rwnd, cwnd)，两套机制各解决接收方容量和网络容量
- rwnd 由 ACK 通告；零窗口靠 persist 探测报文避免死锁
- 糊涂窗口：接收方攒够再通告，发送方用 Nagle
- 16 位窗口不够 → window scaling 选项
- 慢启动指数、拥塞避免线性、3 个重复 ACK 触发快重传+快恢复
- 超时丢包 cwnd 归 1，重复 ACK 只减半——这是关键区别
- RTO=SRTT+4*RTTV，Karn 算法不采样重传包
- 跨地域/高丢包链路考虑 BBR 而非依赖丢包

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的粘包和拆包是什么？怎么解决？', 1, NOW(), NOW(), 0),
(445, '粘包拆包', 'TCP 的粘包和拆包是什么？怎么解决？', '["TCP/IP", "TCP", "协议设计"]', '**根因只有一句话：TCP 是字节流协议，没有消息边界。** 发送方 write 了两次，接收方可能一次 read 到两条（粘包），也可能只读到半条（拆包）。它不是 bug，是 TCP 的设计——Nagle 合并小包、MSS 拆分大包、接收方缓冲区按字节读，都会让"消息"和"包"不对应。

UDP 没这个问题：每个数据报边界保留，但代价是可能整包丢失。

**四种边界方案**：
1. **定长**：每条消息固定 N 字节，不足补齐。实现最简单，但浪费且限制内容长度，实际只用于极固定的场景（如某些硬件协议）。
2. **分隔符**：用特殊字符结尾，如 `\\r\\n`（HTTP 头部、Redis RESP 协议）。缺点是内容里出现分隔符必须转义，且解析要扫描。Redis 的 RESP 就是"数组头 + 每个元素长度 + 内容"，把分隔符和长度结合了。
3. **长度字段（工业标准）**：报文头固定几字节表示 body 长度，先读头再按长度读 body。Netty 直接提供 `LengthFieldBasedFrameDecoder`，只需配 5 个参数（offset/length/adjustment/skip/strip）。绝大多数 RPC 框架（Dubbo、gRPC 的 HTTP/2 帧、Thrift、Protobuf over socket）都是这个方案。
4. **协议自身规则**：HTTP 用 `Content-Length` 或 `Transfer-Encoding: chunked`，本质还是长度字段。

**一个典型的读半包代码骨架**（面试写这个比背概念有用）：
```java
// Netty: 消息头 4 字节长度 + body
pipeline.addLast(new LengthFieldBasedFrameDecoder(
        1024 * 1024,   // 最大帧长，防恶意超大长度把内存打爆
        0, 4,          // 长度字段在偏移 0，占 4 字节
        0, 4));        // 长度不含自身、解码时跳过这 4 字节
pipeline.addLast(new MyMessageDecoder());
```

**必须注意的三个坑**：
- **最大帧长一定要设**，否则长度字段被篡改或错乱时按 4GB 分配缓冲区，直接 OOM。这是真实的协议层安全漏洞。
- **字节序要固定**（一般大端网络序），Java 的 `ByteOrder.BIG_ENDIAN` 是默认，但和某些设备对接时要显式约定。
- **拆包后要保证同一连接内消息有序**，如果业务要乱序并发，就得自己加序列号 + 响应匹配（Dubbo 的 invokeId 就是这个用途），否则响应会串到别的请求上。

顺带回答常见追问："HTTP 有粘包问题吗？"——HTTP over TCP 同样需要边界处理，只是被 `Content-Length`/chunked 解决了；而 HTTP/2 用二进制分帧（9 字节帧头含 24 位长度），帧边界天然明确。', 2, '答题提纲：
- 根因：TCP 是字节流，没有消息边界，不是 bug
- UDP 保留边界但可能整包丢
- 四方案：定长/分隔符/长度字段（主流）/协议自带规则
- Netty LengthFieldBasedFrameDecoder 是标准实现
- 必须设最大帧长，否则长度字段异常导致 OOM
- 并发响应要自己带序列号匹配请求

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(446, 'Nagle 与延迟确认', 'Nagle 算法是什么？为什么它和延迟确认一起会造成 40ms 延迟？', '["TCP/IP", "TCP", "性能"]', '**Nagle 算法**解决"小报文过多导致头部开销和网络拥塞"：当有已发送但未被确认的数据时，新的小数据（< MSS）**不立即发**，攒着；等到前一个包被 ACK，或者攒够一个 MSS 才发出去。效果是把一串小写合并成一个包，在 SSH 终端、键击类协议上收益明显。

**延迟确认**（Delayed ACK）是接收方侧的对称优化：收到数据不必立刻 ACK，最多等 **40ms（Linux 的 TCP_DELACK_MAX）**，指望能"搭车"——如果这段时间自己要回数据，就把 ACK  piggyback 在响应包里，省一个纯 ACK 包。

**两者相撞就出事**（这是这题的全部重点）：
```
发送方：有未确认的小包 → 按 Nagle 规则等 ACK
接收方：收到小包 → 按延迟 ACK 规则等 40ms 再 ACK（想搭车）
发送方：等不到 ACK → 不发下一批
接收方：40ms 到 → 发 ACK
→ 每个来回固定多 40ms
```
经典表现是"本地测试正常、线上每次请求固定慢 40ms"，或者数据库/Redis 的批量小写入延迟异常。判断依据：抓包看到大量数据包的 ACK 时间戳正好间隔 40ms 左右。

**解法**：
- 发送方关 Nagle：`setsockopt(TCP_NODELAY)`。**几乎所有 RPC 框架都默认开启 NODELAY**（Netty 的 `ChannelOption.TCP_NODELAY` 默认 true、MySQL/Redis 客户端也是），因为请求-响应型协议不想吃这个延迟。
- 或者反过来用 `TCP_CORK`/`TCP_QUICKACK`：CORK 是"我明确知道要攒够一个 MSS 再发"（发送大文件、连续 write 多次时高效），和 Nagle 的区别是 CORK 不看是否有未确认包，只看有没有凑满 MSS，且可以显式解除；QUICKACK 是接收方关掉延迟确认、立即 ACK（但它是**一次性**的，内核之后可能又恢复延迟模式，所以要持续监测时得每次 read 前设置）。
- 应用层批量：把多次小写合并成一次（Redis pipeline、JDBC batch），这是最根本的做法——比调内核参数有效。

**面试时的一句话结论**：交互式/请求响应型服务应关 Nagle（NODELAY），大块流式传输可以留着或用 CORK；而 40ms 延迟是 Nagle + Delayed ACK 交互产生的，不是网络问题，别去查带宽。', 3, '答题提纲：
- Nagle：有未确认小包时攒着，减少小报文
- 延迟确认：接收方最多等 40ms 想搭车回 ACK
- 两者互等 → 每来回固定 +40ms
- 识别方法：抓包看 ACK 间隔约 40ms
- 解法：TCP_NODELAY（RPC 框架默认关 Nagle）
- CORK 与 Nagle 区别：只看 MSS、可显式解除；QUICKACK 是一次性
- 应用层批量写才是根治

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(447, '心跳与半开连接', 'TCP 有 keepalive，为什么还要应用层心跳？', '["TCP/IP", "TCP", "长连接"]', '**TCP keepalive 的三个致命不足**：
1. **默认太慢**：Linux 默认空闲 **2 小时**才开始探测（`tcp_keepalive_time=7200`），每 75 秒发一次、共 10 次（`tcp_keepalive_intvl`/`tcp_keepalive_probes`），也就是说最坏要 2 小时 12 分才发现连接已死。可调小，但它是**全局 socket 选项**，会影响这台机器上所有连接。
2. **只能证明对端内核活着，不能证明对端应用活着**。keepalive 探测包由内核直接回应，即使对端进程已经卡死（Full GC、线程池耗尽、死锁）但内核还在，探测照样成功——而这正是你需要知道的故障。
3. **中间设备会自己切断**。NAT 网关、云厂商 LB、防火墙普遍有连接跟踪表项超时（常见 5~15 分钟空闲就删表项），keepalive 间隔如果大于它，链路会被静默掐断。反过来，探测包也可能被这些设备直接丢弃而不报错。

**应用层心跳的价值**：它是一个**真实的业务往返**——发一个 ping，等一个 pong，能证明"对端进程能收、能处理、能回"。所以 Netty/gRPC/Dubbo/Kafka 都有自己的心跳（gRPC 有 `keepalive time/timeout` 和 `permit_without_stream`，HTTP/2 有 PING 帧），而不是依赖 TCP keepalive。

**设计要点（踩过坑的人才会说的部分）**：
- **间隔要小于链路上最短的那个超时**：取 min(NAT/LB 空闲超时, 服务端 idle 超时) 的 1/3~1/2。云 LB 常见 350 秒空闲超时，心跳设 30~60 秒是常规做法。
- **超时要独立于心跳**：连续 N 次（一般 2~3 次）没收到 pong 就主动关闭连接并重建，而不是等 TCP 超时。
- **半开连接（half-open）的识别**：客户端断电/网络被拔，服务端不知情，继续往这个连接写数据。表现是写缓冲区满后 write 阻塞或返回成功但永远收不到响应。解法是**写超时 + `TCP_USER_TIMEOUT`**（Linux 3.7+，指定"数据发出后多久未被 ACK 就报错关闭"，比 keepalive 精确），或者靠心跳发现。
- **别把心跳当业务通道**：心跳包要极小、无副作用、可幂等；也不要因为加了心跳就省掉断线重连——重连必须带**指数退避 + 抖动**，否则服务重启瞬间几千个客户端同时重连会把它打死（惊群/重连风暴）。
- **服务端要能识别僵尸连接**：主动清理超过 2~3 个心跳周期没发心跳的连接，释放文件描述符。

一句话总结：TCP keepalive 管的是"链路还在不在"，应用层心跳管的是"对方进程还活着不活着"，两者不可互相替代；生产上通常**都开**（心跳为主，keepalive 作为兜底）。', 3, '答题提纲：
- keepalive 默认 2 小时太慢、且是全局选项
- keepalive 由内核应答，探测不到对端应用卡死
- NAT/LB 有连接跟踪超时，会静默掐断空闲连接
- 应用层心跳是真实业务往返，能证明进程可用
- 间隔取最短超时的 1/3~1/2，连续 N 次无 pong 主动断
- 半开连接靠写超时 + TCP_USER_TIMEOUT 或心跳发现
- 重连必须指数退避+抖动，防重连风暴

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(448, '从输入 URL 到页面展示', '在浏览器输入一个网址到页面展示，中间发生了什么？', '["网络分层", "综合", "全链路"]', '这题考的不是背流程，而是**能不能按层展开并说出每层的取舍**。我按"能讲 5 分钟"的深度组织。

**1. URL 解析与安全检查**：判断是 URL 还是搜索词；浏览器可能先做恶意站点黑名单（Safe Browsing）本地前缀匹配。HTTPS 站点会检查证书固定策略、HSTS 列表（有则直接把 http 升级为 https，跳过一次重定向）。

**2. DNS 解析**（多级缓存，逐层未命中才往下）
```
浏览器 DNS 缓存 → 操作系统缓存 / hosts 文件 → 本地 DNS（LDNS，运营商递归服务器）
  → 根域名服务器 → 顶级域（.com）→ 权威域名服务器
```
LDNS 命中就结束（大多数情况）。拿到 A/AAAA 记录后按 TTL 缓存。CDN 场景下权威服务器会**根据 LDNS 的出口 IP 返回最近的边缘节点**（GSLB），这也是为什么同一域名在不同网络解析到不同 IP。规避运营商 DNS 劫持可以用 DoH/DoT 或 HTTPDNS（走 HTTP 直接问服务商要 IP）。

**3. 建立 TCP 连接**
- 三次握手（选源端口、协商 MSS、窗口缩放、SACK 等选项）。
- 如果是 HTTPS，再走 TLS 握手：1.2 是 2 RTT，1.3 是 1 RTT（会话恢复可 0-RTT）。
- 连接复用：同一站点已有空闲 keep-alive 连接就直接用，省掉整个建连时间。浏览器对同域名有并发连接数限制（约 6），这也是历史上"域名分片"优化的由来（HTTP/2 之后反而不推荐）。

**4. 发送请求**：方法、路径、头部（Cookie、Accept-Encoding、User-Agent、缓存协商头 If-None-Match/If-Modified-Since）、body。HTTP/2 下这些变成 HPACK 压缩后的帧，多条请求复用一条 TCP 连接。

**5. 服务端处理**（这一段最能体现工程能力，别跳过）
DNS → CDN（命中直接返回）→ LB（四层 LVS/七层 Nginx）→ 网关鉴权/限流 → 应用（本地缓存 Caffeine → Redis → DB，多级缓存）→ 模板/JSON 序列化 → 返回。中间任何一层都可能返回 304、缓存命中或降级。

**6. 响应与缓存判定**：先看强缓存（`Cache-Control: max-age`）是否有效，有效则**连 TCP 都不用建**（从磁盘/内存缓存直接读）；否则带协商头发请求，服务端比对 ETag/Last-Modified 返回 304（只传头部，body 复用本地）。

**7. 浏览器解析与渲染**
- HTML 自上而下解析构建 **DOM 树**；遇到同步 `<script>` 会暂停解析去下载执行（这就是脚本放底部或加 `defer`/`async` 的原因）；CSS 下载不阻塞 DOM 构建但**阻塞渲染**，且 CSS 后面的 script 会被它挡住。
- 构建 **CSSOM** → 合并成 **Render Tree** → **Layout**（几何位置，触发重排）→ **Paint**（像素绘制，触发重绘）→ **Composite**（图层合成，GPU）。
- 图片等异步资源并行下载；解析过程中遇到 `<link rel=preload>`、`dns-prefetch`、`preconnect` 会提前建连。
- 回流/重绘的性能问题就出在 Layout/Paint 阶段，`transform`/`opacity` 只走合成层所以动画流畅。

**8. 后续**：JS 执行可能发起 XHR/fetch（走同源策略，跨域要 CORS 预检）、建立 WebSocket、上报埋点。首屏指标（FCP/LCP/TTI）就是这条链路上不同时刻的采样。

**答题收口**：如果时间紧，说清四步就够——DNS → TCP/TLS 建连 → 请求与响应（含缓存判定）→ 解析渲染；然后主动挑一个点深入（比如"我想展开说下这一层的 CDN 回源策略"），比平铺直叙更能体现层次。', 2, '答题提纲：
- URL 解析 + HSTS 升级
- DNS 多级缓存：浏览器→系统→LDNS→根/顶级/权威，CDN 按 LDNS 就近返回
- TCP 三次握手 + TLS（1.2 两 RTT / 1.3 一 RTT），keep-alive 复用省建连
- 请求头带协商缓存字段
- 服务端链路：CDN→LB→网关→多级缓存→DB
- 响应先判强缓存，未命中才可能 304
- 渲染：DOM+CSSOM→Render Tree→Layout→Paint→Composite
- 脚本 defer/async、CSS 阻塞渲染这些细节是加分项

同主题高频追问：
- 数据包是怎么从一台机器到另一台机器的？ARP 起什么作用？
- NAT 是什么？它带来了什么问题，P2P 通信怎么穿透？', 1, NOW(), NOW(), 0),
(449, 'ARP 与跨网段通信', '数据包是怎么从一台机器到另一台机器的？ARP 起什么作用？', '["网络分层", "网络层", "链路层"]', '关键认知：**IP 地址负责"找到哪个网络里的哪台机器"，MAC 地址只负责"这一跳交给谁"**。每经过一个路由器，源/目的 MAC 都会改写，而源/目的 IP 全程不变（NAT 除外）。

**同一网段**：
```
1) 主机查路由表：目的 IP 与自己在同一子网 → 直连，下一跳就是目的本身
2) ARP 请求（广播）："谁是 192.168.1.20？告诉 192.168.1.10"
3) 目标回 ARP 响应（单播）：MAC 是 aa:bb:...
4) 以太网帧头填 目的MAC=目标、源MAC=自己，发出
```

**跨网段**：
```
1) 查路由表：目的不在本子网 → 匹配默认路由，下一跳是网关
2) ARP 请求的是**网关的 MAC**（不是目的主机的 MAC！这是最常见的答错点）
3) 帧发给网关；路由器解封装、查自己的路由表、改写源 MAC 为自己出接口 MAC、
   目的 MAC 为下一跳 MAC，TTL 减 1 后转发
4) 每一跳重复，直到到达目的网段
```

**ARP 本身**：协议号 0x0806，工作在链路层之上（常称 2.5 层）；有本地缓存表（`arp -a`），条目有老化时间； gratuitous ARP（免费 ARP）用于主动通告自己的 MAC（IP 变更后或做高可用漂移，VRRP/keepalived 的 VIP 切换就靠它让交换机立即更新 MAC 表，避免流量黑洞）。

**两个工程相关问题**：
- **ARP 欺骗/风暴**：局域网内有人伪造 ARP 响应，把网关 MAC 指向自己（中间人攻击）；或大规模扫描导致 ARP 广播风暴。防御：交换机端口安全、静态 ARP 绑定、DAI（Dynamic ARP Inspection）。
- **ARP 表满 / 广播域过大**：一个 VLAN 内容器数量爆炸（云环境常见）会让 ARP 广播占用大量带宽，这也是很多平台把容器网络做 overlay（VXLAN）并限制子网规模的原因之一。

**顺带说清 TTL 与分片**：TTL 是 IP 头字段（不是 hop count 之外的东西），每跳减 1、为 0 丢弃并回 ICMP Time Exceeded——traceroute 就是利用这个机制，依次发 TTL=1,2,3... 的包，把路径上每一跳的 ICMP 回应打印出来（Linux traceroute 默认发 UDP 高端口，`-T` 用 TCP SYN，`-I` 用 ICMP echo）。分片发生在 IP 层：超过路径 MTU 就分片，DF 位置 1 则返回 ICMP "需要分片"，PMTUD（路径 MTU 发现）就是靠这个探测；分片任一丢失整个数据报重传，所以 UDP 大包分片很危险。', 2, '答题提纲：
- IP 定位主机、MAC 只负责一跳；每过路由 MAC 改写、IP 不变
- 同网段：ARP 广播问目标 MAC
- 跨网段：ARP 问的是网关 MAC（最易答错）
- 路由器改源/目的 MAC、TTL 减 1
- 免费 ARP 用于 VIP 漂移，让交换机立即更新
- ARP 欺骗/风暴的防御：端口安全、静态绑定、DAI
- TTL 与 traceroute、DF 位与 PMTUD、分片任一丢失即整体重传

同主题高频追问：
- 在浏览器输入一个网址到页面展示，中间发生了什么？
- NAT 是什么？它带来了什么问题，P2P 通信怎么穿透？', 1, NOW(), NOW(), 0),
(450, 'NAT 与内网穿透', 'NAT 是什么？它带来了什么问题，P2P 通信怎么穿透？', '["网络分层", "网络层", "P2P"]', '**NAT（网络地址转换）** 存在的主要理由是 IPv4 地址不够：私网地址（10/8、172.16/12、192.168/16）可以在内网重复使用，出网时由网关替换成公网 IP + 一个新的源端口，并在连接跟踪表里记下映射，回程再反向替换。家庭路由器和云 VPC 都是这个模型。

**四种实现差别很大**（决定 P2P 能不能直连）：
- 全锥形（Full Cone）：一旦映射建立，任何外部主机都可以用这个公网端口发进来。**最友好，几乎不存在了**。
- 受限锥形（Restricted）：只有我主动发过包的**IP**能回。
- 端口受限锥形（Port Restricted）：必须是我发过包的 **IP:端口**才能回。
- 对称型（Symmetric）：给不同目的地址通信时会**分配不同的公网端口**。**最难缠**，因为即使双方都知道对方公网地址，端口也对不上，必须走中继。

**NAT 带来的工程问题**：
1. **外部无法主动连入内网服务**：这是所有内网穿透工具（frp/ngrok）存在的原因——由内网机器主动建立一条到公网服务器的长连接，再把外部流量从这条连接回灌。
2. **连接跟踪表项有超时**：UDP 映射常在 30 秒~几分钟内没有流量就被清除，所以 UDP 类长连接（音视频、MQTT over UDP）必须靠周期性心跳保活，间隔要小于最短的那个 NAT 超时。TCP 也一样，只是通常更长（常见 5~15 分钟）。
3. **表满直接丢包**：`nf_conntrack: table full, dropping packet` 是云主机上很典型的故障——`nf_conntrack_max` 太小或 TIME_WAIT 太多把表占满，新连接被静默丢弃。排查用 `sysctl net.netfilter.nf_conntrack_count`。
4. **端口耗尽**：一台机器通过代理访问外网时，源端口只有约 6 万个/目标 IP:端口组合，高并发短连接会撞上限（这也是长连接池的价值）。
5. **真实客户端 IP 丢失**：多层 NAT 后服务端看到的是 LB 的 IP，要靠 `X-Forwarded-For`（可被伪造，要在可信网关层覆写）或 Proxy Protocol（TCP 层携带，不被七层改写影响）还原。

**P2P 怎么穿透（WebRTC 的 ICE 流程）**：
```
1) 收集候选地址：host（本机内网地址）→ srflx（STUN 探测到的公网映射地址）
   → relay（TURN 服务器中继地址，兜底）
2) 通过信令服务器交换双方的候选列表
3) 两两组合做连通性检查（STUN 绑定请求互相打洞），按优先级选出第一条能通的
4) 全都打不通 → 走 TURN 中继（有带宽成本，但保证一定连通）
```
STUN 只能发现"我的公网映射是什么"，对付不了对称型 NAT；TURN 是必然存在的兜底。所以做音视频/WebRTC 一定要预算 TURN 流量成本。

**IPv6 的定位**：地址空间大到不需要 NAT，端到端连通性回归，P2P 难度显著下降；但现实中很多网络仍然出于安全策略做防火墙/NPTv6，所以"NAT 会随 IPv6 消失"这句话要打个折。', 2, '答题提纲：
- NAT 用私网地址+端口映射复用公网 IP，回程靠连接跟踪表反向替换
- 四种锥形：全锥形到对称型，对称型最难（端口随目的变化）
- 问题：外部连不进（靠 frp 反向隧道）、表项超时（要心跳）、conntrack 满丢包、端口耗尽、真实 IP 丢失
- ICE：host/srflx/relay 三类候选 + STUN 打洞 + TURN 兜底
- STUN 探测映射但解决不了对称型 NAT
- IPv6 让端到端回归，但防火墙策略仍在

同主题高频追问：
- 在浏览器输入一个网址到页面展示，中间发生了什么？
- 数据包是怎么从一台机器到另一台机器的？ARP 起什么作用？', 1, NOW(), NOW(), 0),
(451, '偶发超时怎么定位', '线上接口偶发超时，怎么从网络层面定位？', '["网络层排障", "排障", "稳定性"]', '我按"先分段计时，再看内核计数器，最后抓包"三步走，因为**抓包成本高且不一定能定位到**。

**第一步：分段计时，确定问题在哪一段**
```bash
# 客户端侧：把一次请求拆成 DNS/连接/TLS/首字节/总耗时
curl -o /dev/null -sS -w ''dns=%{time_namelookup} connect=%{time_connect} ''
curl -w ''tls=%{time_appconnect} ttfb=%{time_starttransfer} total=%{time_total}\\n'' https://api.internal/ping
mtr -rwzbc 100 <ip>       # 持续观测每一跳的丢包率与延迟分布，比 traceroute 有用
ping -i 0.2 -c 200 <ip>   # 看是否有周期性尖刺（GC/备份任务/网卡队列）
```
判读规则：**connect 高** → 建连问题（握手丢包、SYN 重传、连接队列溢出、被防火墙限速）；**connect 正常但 ttfb 高** → 服务端处理慢或响应链路问题；**total 大而 ttfb 正常** → 带宽/大包/重传。

**第二步：看内核计数器，验证假设**
```bash
ss -s                                   # 各状态连接数总览
ss -tan state time-wait | wc -l         # TIME_WAIT 规模
ss -tno state established ''( dport = :6379 )'' | head   # 看具体连接的 timers（重传定时器！）
netstat -s | grep -Ei ''retrans|overflow|listen queue|prune''
#   ^ TCPTimeouts(retrans) / "times the listen queue of a socket overflowed" / "pruned" 是关键三项
nstat -az | grep -Ei ''TcpRetrans|TcpExtListenDrops|TcpExtListenOverflows|TcpInErrs''
dmesg -T | grep -i conntrack            # nf_conntrack: table full
```
三个高频结论：
- **ListenOverflows 持续增长** → 全连接队列满，`somaxconn` + 应用 backlog 太小，或后端处理慢导致 accept 不过来。表现就是客户端偶发连接超时/重传，但服务端 CPU 不高。
- **SYN 重传多** → 半连接队列满或链路丢包，或被安全设备限速。
- **TcpExtTWKilled / cannot assign requested address** → 本地端口耗尽，通常是高并发短连接且目标单一。

**第三步：抓包（决定性证据，但要会挑地方）**
```bash
tcpdump -i any -nn -s0 -w /tmp/cap.pcap ''host <peer> and tcp port 8080'' -c 20000
```
在 **两端同时抓**，对比同一个包的时间戳就能区分"网络慢"还是"对端处理慢"。看这几种形态：
- 客户端发出 SYN，服务端**没收到** → 中间被丢（防火墙/安全组/conntrack）。
- 服务端收到 SYN 但没回 SYN-ACK → 队列满或应用没 accept。
- 大量 **dup ACK / retransmission** → 链路丢包。
- **Zero Window** → 对端接收缓冲满，是应用读得慢，不是网络问题（这个结论经常反转排查方向）。
- 服务端主动 **RST** → 连接被重置，常见于对端进程重启、conntrack 表项过期、或中间设备超时。

**第四步：别忘了非网络因素**（这是资深候选人的分水岭）：偶发超时的成因里，网络问题占比其实不高，更多是——服务端 Full GC 停顿（对齐 GC 日志时间点）、线程池/连接池耗尽（等待获取连接的时间算进了超时）、DNS 服务器抖动（LDNS 偶发 5 秒超时，Java 的 `networkaddress.cache.ttl` 和负缓存要单独配）、跨可用区/跨地域链路抖动、宿主机资源争抢（云上的 noisy neighbor）、以及**超时配置本身不合理**（下游 3 秒超时、上游 2 秒超时，导致上游先报错而下游还在跑）。

**收口方法**：把这三样东西做齐，偶发超时问题基本都能定位——① 全链路 traceId + 每段耗时（本项目用拦截器把 DB/Redis/ES 各段耗时打进日志）；② 内核计数器的监控曲线（node_exporter 的 `node_netstat_Tcp_*`）；③ 一键抓包脚本，能在故障复现时立刻拿到 pcap。', 3, '答题提纲：
- 先分段计时（curl time_* / mtr / ping）确定问题在哪一段
- connect 高=建连问题；ttfb 高=服务端慢；total 大=传输段
- 内核计数器：ListenOverflows、SYN 重传、TWKilled、conntrack full
- 两端同时抓包对比时间戳，区分网络与对端处理
- Zero Window 说明是应用读得慢，方向要反转
- 非网络因素更多：GC 停顿、连接池耗尽、DNS 抖动、超时链路倒挂
- 长期方案：分段耗时日志 + 内核指标监控 + 一键抓包

同主题高频追问：
- ping 不通就等于服务不通吗？说说 ICMP 和 traceroute 的原理
- 线上抓包排查网络问题，tcpdump / Wireshark 你怎么用？', 1, NOW(), NOW(), 0),
(452, 'HTTP/1.1、2、3 的区别', 'HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？', '["HTTP", "协议演进"]', '每一版都是在补上一版最痛的那个洞，按这个逻辑讲才有条理。

**HTTP/1.0 → 1.1：解决"每次请求都重新建连"**
- 1.0 默认每个请求一次 TCP 连接，建连+慢启动成本极高。1.1 默认 `Connection: keep-alive`，一条连接上串行复用多个请求。
- 引入**管线化（pipelining）**：允许连续发多个请求不等响应。但服务端必须**按顺序回**，第一个响应慢就会堵住后面全部 → **应用层队头阻塞**，加上中间代理支持差，实际几乎没人用（Chrome 早就移除了）。
- 其他：`chunked` 分块传输、`Range` 断点续传、更多方法（PUT/DELETE/OPTIONS/TRACE）和状态码、`Host` 头（1.0 时代一个 IP 只能一个站点，1.1 靠 Host 实现虚拟主机）。
- 浏览器的应对办法是**域名分片 + 6 连接并发**，把串行变并行——这是 1.1 时代所有前端性能优化手册的第一条。

**HTTP/2：解决"一条连接只能串行"**
- **二进制分帧层**是根基：把报文拆成帧（HEADERS / DATA / ...），每个帧带 3 字节流 ID + 1 字节类型/标志 + 4 字节长度。同一连接上多个**流**（stream）的帧可以乱序穿插、各自重组 → **多路复用**，彻底消除应用层队头阻塞。
- **HPACK 头部压缩**：静态表（61 个常见头）+ 动态表（连接期间累积）+ 哈夫曼编码。重复的 Cookie/UA 只传索引，几 KB 的头能压到几十字节。而且头部压缩是**整条连接共享上下文**的，所以头部不能随便加密（这也带来安全侧的 BREACH/CRIME 攻击面）。
- **服务端推送（Server Push）**：响应里主动带上 `link rel=preload` 类资源。实践中基本失败——推的资源客户端可能已缓存，且无法感知缓存，Chrome 在 2022 年移除了 push 支持，改用 `103 Early Hints` 或 `preconnect`。这个"方案被否"的结论值得讲，说明你关注协议落地情况。
- **流优先级**与**连接级流量控制窗口**。
- **遗留问题**：多路复用跑在 TCP 上，**TCP 层队头阻塞还在**——一个 TCP 段丢了，内核为保证有序会把后面所有已到达的数据都压着不交付，于是所有 HTTP/2 流一起卡住。这是 HTTP/3 的立项理由。
- 另外 HTTP/2 需要 TLS 才能被浏览器支持（h2 是 ALPN 协商出来的），事实上的明文版 h2c 只在内部服务间用。

**HTTP/3 / QUIC：解决"TCP 层队头阻塞 + 建连慢 + 换网断连"**
- 跑在 **UDP** 上，用户态实现可靠传输，每个流的丢包恢复独立：一个包丢了只影响包含它的那条流，其他流继续交付。
- **0-RTT 建连**：QUIC 把 TLS 1.3 握手整合进连接建立，首次 1 RTT，重连时可以在第一个包就带数据（0-RTT 有重放风险，见对应条目）。
- **连接迁移**：连接用 **Connection ID** 标识而不是四元组，手机从 Wi-Fi 切到 4G（源 IP 变了）连接不断。这在移动场景是质变。
- **拥塞控制在用户态可插拔**（默认 pico/reno，可换 BBR），协议能随应用发布迭代，不用等内核升级——这也是 QUIC 最大的工程优势之一。
- 代价：CPU 开销比内核 TCP 高（每次收发要走用户态↔内核态）、中间设备可能限速/丢弃 UDP、初始包大小受地址验证限制（约 1440 字节）、以及丢包时延抖动对实时业务的影响。

**一句话收口**：1.1 解决连接复用、2 解决请求复用、3 解决传输层复用并把加密和迁移做进协议。追问"我们线上该用哪个"时答：对外 API 保持 1.1（生态兼容与工具链成熟），面向浏览器/移动端的入口上 h2/h3（Nginx/CDN 侧开启即可，服务端代码无感），内部微服务 RPC 用 gRPC（h2）。', 2, '答题提纲：
- 1.1：keep-alive 复用连接，管线化因按序响应而失败
- 2：二进制分帧→多路复用（消除应用层队头阻塞）+ HPACK + 优先级；push 已被移除
- 2 的遗留问题：TCP 层队头阻塞仍在
- 3/QUIC：UDP 用户态、按流独立恢复、0-RTT、Connection ID 连接迁移、拥塞控制可插拔
- QUIC 代价：CPU、UDP 被限速、地址验证限制初始窗口
- 选型：对外 1.1、入口 h2/h3、内部 gRPC

同主题高频追问：
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？
- 什么是跨域？CORS 的简单请求和预检请求有什么区别？', 1, NOW(), NOW(), 0),
(453, 'GET 和 POST 的区别', 'GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？', '["HTTP", "语义"]', '先给结论：**协议层面只有语义差别，没有"能不能改数据"的强制力**——用 GET 删库是完全可以的（很多 CSRF 攻击就是这么打的）。

**规范层面的区别**
| | GET | POST |
|---|---|---|
| 语义 | 读取资源，**安全（不改变服务器状态）** | 提交数据、创建资源 |
| 幂等 | 是 | 否（重复提交会创建多条） |
| 参数位置 | query string | 请求体（也可以有 query） |
| 缓存 | 可被缓存（URL 是 key 的一部分） | 默认不缓存 |
| 浏览器历史/书签 | 会保留 | 不会 |
| 编码 | URL 百分号编码，只能 ASCII | body 可用任意编码（UTF-8、二进制、multipart） |

**三个必须纠正的常见误解**：
1. **"GET 参数长度有限制"不准确**。HTTP 协议对 URL 长度没有任何限制，限制来自实现：浏览器地址栏约 2000~8000 字符，**服务端**才是硬约束——Tomcat `maxHttpHeaderSize` 默认 8KB，Nginx `large_client_header_buffers` 默认 4 个 8k，超过返回 **414 URI Too Long**（或 431 头过大）。所以"GET 不能传长数据"的真实原因是它会撑爆请求头缓冲区，而不是协议禁止。
2. **"GET 比 POST 快"没有依据**。两者都是一次请求一次响应。差异在于 GET 参数在头里、POST 多一段 body，量级可忽略；但如果服务端对 POST 做了额外校验/幂等处理，可能确实慢一点。
3. **"POST 比 GET 安全"是错的**。都是明文（除非 HTTPS），抓包看到的没区别。敏感数据的安全只取决于**是否走 TLS**，不取决于方法。

**幂等性（idempotent）才是这题真正想考的**：同一请求执行一次和执行 N 次，服务器状态相同。
- 幂等：GET、HEAD、PUT（整体替换，所以重复设同一个值幂等）、DELETE、OPTIONS、TRACE
- 不幂等：POST、PATCH
- 幂等 ≠ 安全：POST 登录不幂等但也不改变业务数据；GET 触发扣款是安全方法却改了状态。

**工程实践里的三条推论**：
1. **重试只能对幂等方法做**。HttpClient/Feign 默认只对 GET 等幂等方法自动重试；对 POST 重试必须业务自己保证幂等（幂等号/唯一索引/状态机 CAS），否则网络抖动重试就会重复下单。这是"接口幂等怎么设计"这道追问的入口。
2. **写操作用 POST/PUT/PATCH 并保证服务端幂等**：常见做法是客户端生成 `requestId` 作为幂等键，服务端用 Redis SETNX 或 DB 唯一索引拦截重复。
3. **别用 GET 做状态变更**，因为浏览器预取、爬虫、CDN、代理缓存、Referer 泄露、日志记录都可能让它被意外触发多次。

补一个 REST 视角：`GET /orders/1` 读、`PUT /orders/1` 全量替换、`PATCH /orders/1` 局部更新、`DELETE /orders/1` 删；实际项目里大量用 `POST /order/cancel` 这种动作式接口，因为业务操作往往不幂等也映射不到资源动词——这不丢人，说清取舍比硬套 REST 更专业。', 1, '答题提纲：
- 协议只规定语义：GET 安全幂等、POST 提交不幂等
- 参数位置/缓存/编码差异
- 误解一：URL 长度限制来自 Tomcat/Nginx 缓冲区，不是协议
- 误解二：GET 不比 POST 快；误解三：POST 不比 GET 安全（只看有没有 TLS）
- 幂等定义与重试策略的关系：只对幂等方法自动重试
- 写接口要幂等：requestId + SETNX/唯一索引
- 不要用 GET 改状态（预取、爬虫、缓存、Referer 都会误触发）

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？
- 什么是跨域？CORS 的简单请求和预检请求有什么区别？', 1, NOW(), NOW(), 0),
(454, 'HTTP 缓存机制', 'HTTP 的强缓存和协商缓存是怎么工作的？', '["HTTP", "缓存", "前端"]', '两级判定，**先看强缓存（不发请求），再看协商缓存（发请求但可能不传 body）**。

**强缓存**：命中就完全不走网络，DevTools 显示 `(from disk cache)` / `(from memory cache)`。
- `Cache-Control`（HTTP/1.1，优先级高于 `Expires`）：
  - `max-age=31536000` 从**响应时间**起算的有效期（相对时间，不受客户端时钟偏差影响，这是它取代 Expires 的原因）
  - `no-cache`：**可以缓存，但每次使用前必须回源校验**（名字极具误导性，它不是"不缓存"）
  - `no-store`：真正的不缓存任何副本，敏感数据（含 PII、支付页）必须用它
  - `public` / `private`：能否被 CDN/代理等共享缓存存；带用户数据的接口要 `private`
  - `must-revalidate`：过期后不允许用陈旧副本（网络故障时也不能），宁可报错
  - `s-maxage`：单独给 CDN/Squid 这类共享缓存设的时长，可覆盖 max-age
- `Expires: <绝对时间>`：HTTP/1.0 遗留，受客户端时钟影响，两者同时存在时 Cache-Control 优先。

**协商缓存**：强缓存失效后，客户端带条件头回源，服务端判定未变则返回 **304**（无 body，省的是传输不是 RTT）：
- `ETag` / `If-None-Match`：资源指纹（内容 hash 或版本号）。**优先级高于 Last-Modified**，能解决"1 秒内改了两次"和"内容没变但 mtime 变了"的问题。
- `Last-Modified` / `If-Modified-Since`：秒级精度，且依赖文件 mtime。
- 注意 ETag 在集群下要用**内容 hash 或版本号**，别用 inode/mtime——否则不同机器的 ETag 不一致，会一直 200 全量返回（这是个真实的线上坑，负载均衡后命中率莫名下降常源于此）。

**实践组合（这是面试官想听的）**：
```
# 带内容 hash 的静态资源：一年强缓存，永不协商
index.3f8a2c.js   → Cache-Control: public, max-age=31536000, immutable

# HTML 入口：必须协商，否则改了资源名用户拿不到
index.html        → Cache-Control: no-cache        （配合 ETag）

# 用户数据接口：默认不缓存，需要时短强缓存
/api/me           → Cache-Control: no-store
/api/config       → Cache-Control: public, max-age=60, s-maxage=300
```
核心思路是"**文件名带 hash + HTML 不缓存**"：资源内容变了文件名就变，HTML 引用新名字，用户立刻拿到新版本，而旧文件可以永久缓存不占带宽。这比调 max-age 稳健得多。

**顺带三个高频追问**：
- **Vary 头**：`Vary: Accept-Encoding, Origin` 会把缓存按这些请求头的值分份存储。CDN 上 Vary 配错会导致缓存命中率暴跌或串用户数据（`Vary: Cookie` 基本等于放弃缓存）。
- **304 也要一次 RTT**，所以对首屏关键资源更有效的是 preload/preconnect 或直接内联。
- **前端路由 SPA 的白屏问题**：HTML 被 CDN 缓存了旧版本、引用的旧 hash JS 已下线 → 404 白屏。解法是 HTML 绝不长缓存，并在构建时保留上一版资源文件一段时间。', 2, '答题提纲：
- 两级：强缓存不发请求，协商缓存发请求但可能 304 无 body
- Cache-Control 优先于 Expires；max-age 是相对时间
- no-cache=可存但每次校验；no-store=真的不存，敏感数据用
- ETag 优先于 Last-Modified；集群下 ETag 要用内容 hash 不能用 mtime/inode
- 静态资源：文件名 hash + max-age 一年 + immutable；HTML：no-cache
- Vary 决定缓存分份，Vary: Cookie 等于不缓存
- SPA 白屏根因是 HTML 被长缓存，解法是 HTML 不缓存 + 保留旧版本资源

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？
- 什么是跨域？CORS 的简单请求和预检请求有什么区别？', 1, NOW(), NOW(), 0),
(455, '状态码与错误定位', '常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？', '["HTTP", "排障"]', '按"谁的锅"来记最实用。

**2xx 成功**：`200` 通用；`201` 创建成功（POST 建资源，响应带 Location）；`202` 已接受但异步处理（长任务该返回 202 + 任务查询地址，而不是让客户端干等）；`204` 无内容（DELETE 后常用，注意不能带 body）；`206`  Range 分段（断点续传、视频拖动）。

**3xx 重定向**：`301` 永久（**会被浏览器和搜索引擎缓存，域名迁移用它，权重会转移**）；`302` 临时（方法可能从 POST 变 GET，历史行为）；`307` 临时且**必须保持方法和 body**；`308` 永久且保持方法；`304` 协商缓存命中，不是重定向而是"用你本地的"。

**4xx 客户端问题**：
- `400` 请求格式/参数错（JSON 解析失败也常归到这里）
- `401` **未认证**：身份没确认。响应要带 `WWW-Authenticate`。语义上"你是谁"
- `403` **无权限**：身份确认了但不允许。语义上"你能不能"。这个区分不能答反
- `404` 资源不存在（也可能是网关路由没匹配上）
- `405` 方法不允许：GET 接口被 POST 打了
- `406` 内容协商失败（Accept 无法满足）
- `408` 客户端超时：**服务端**等请求体等不到（`keep-alive` 空闲或上传慢），连接可复用
- `409` 冲突：并发写、状态机不允许、唯一键重复
- `413` 请求体过大（Nginx `client_max_body_size` 默认 1MB，上传大文件必调）
- `414` URI 过长（GET 参数塞太多，见对应条目）
- `422` 语义错误：格式对但业务校验不过（REST 里比 400 更精确）
- `429` 请求过多：**限流标准码**，应带 `Retry-After` 告诉客户端等多久
- `431` 请求头过大（Cookie 撑爆缓冲区）
- `451` 因法律原因不可用

**5xx 服务端问题**：
- `500` 应用内部异常（未捕获的异常兜底）
- `501` 功能未实现
- `502` **网关/代理从上游收到了无效响应**：上游进程挂了、连接被拒、返回了不合法的 HTTP。典型场景是后端在重启或崩溃，Nginx 拿不到完整响应
- `503` 服务不可用：**明确的过载或无健康后端**，应带 `Retry-After`；主动限流、发布摘流量、熔断时返回它
- `504` **网关等上游超时**：上游活着但太慢（慢 SQL、下游 RPC 超时）。和 502 的区别是"响应无效"vs"没有响应"
- `499`（Nginx 私有）：**客户端主动断开**。大量 499 通常意味着客户端超时设得比服务端处理时间短，或用户等不及刷新——是性能问题的信号

**排障速查（这部分的经验值最值钱）**：
```
502 且集中在发布时段      → 后端进程重启中/健康检查未就绪，先查 graceful shutdown 与摘流量顺序
504 且伴随慢 SQL 报警      → 上游慢，不是网关问题；看网关超时配置是否小于上游 P99
503 且实例都健康           → 连接数/线程数打满或限流触发
大量 499                   → 客户端超时 < 服务端耗时，把两端超时对齐并加链路耗时日志
429 偶发                   → 限流阈值或窗口太小，看是否用了固定窗口导致临界翻倍
```
**设计 API 时的原则**：状态码表达**传输层结果**，业务错误放在 body 的错误码里（本项目就是 `code=0` 表示成功 + 业务错误码），不要用 500 表达"用户名密码错误"——那会让网关、监控、重试策略全部误判。', 1, '答题提纲：
- 按''谁的锅''分组：4xx 客户端、5xx 服务端
- 401 未认证 vs 403 无权限，不能答反
- 301 永久可缓存且转移 SEO 权重，307/308 保持方法
- 429 要带 Retry-After，408 是服务端等请求体超时
- 502=上游响应无效（进程挂/被拒），504=上游超时（活着但慢）
- 503 是过载或无健康后端，应带 Retry-After
- 499 是客户端主动断开，说明两端超时不匹配
- 状态码表达传输结果，业务错误放 body 错误码

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 什么是跨域？CORS 的简单请求和预检请求有什么区别？', 1, NOW(), NOW(), 0),
(456, '跨域与 CORS', '什么是跨域？CORS 的简单请求和预检请求有什么区别？', '["HTTP", "安全", "前端"]', '**跨域是浏览器同源策略的限制，不是服务端的错误**。同源 = 协议 + 主机 + 端口三者相同，任一不同就是跨域。注意两点常被误解：
- 这是**浏览器行为**：curl、Postman、服务端之间调用完全不受限。
- 判定看 **Origin 头**（协议+主机+端口），跟"跨站（site）"不是一个概念——Cookie 的 SameSite 管的是跨站，CORS 管的是跨域。子域名之间 `a.example.com` 和 `b.example.com` 是跨域但同站。

**CORS 的两条路径**：

*简单请求*（不预检）：方法是 GET/HEAD/POST，且 HTTP 头限制在 CORS-safelisted 那几个（Accept、Accept-Language、Content-Language、Content-Type 且值只能是 `application/x-www-form-urlencoded`/`multipart/form-data`/`text/plain`），且没有 ReadableStream body。浏览器**直接发请求**，靠响应头决定 JS 能不能读到结果：
```
Access-Control-Allow-Origin: https://app.example.com   # 或 *
Access-Control-Allow-Credentials: true                 # 允许带 Cookie
Access-Control-Expose-Headers: X-Total-Count           # 默认 JS 只能读 6 个安全头
```
所以简单请求的"拦截"发生在响应阶段——**服务端其实已经收到并处理了请求**，只是浏览器拒绝把响应交给 JS。这解释了为什么"跨域了但数据库里多了一条记录"。

*预检请求（preflight）*：不满足上面任一条件（比如带 `Authorization` 头、Content-Type 是 `application/json`、用 PUT/DELETE）就会先发一个 **OPTIONS**，带：
```
Origin: https://app.example.com
Access-Control-Request-Method: POST
Access-Control-Request-Headers: authorization,content-type
```
服务端返回 `Allow-Origin` / `Allow-Methods` / `Allow-Headers` / `Max-Age`（预检结果缓存秒数，**一定要设**，否则每个请求都多一次 RTT）。预检失败则真正的请求根本不发。

**带凭证（credentials）时的两条硬规则**（面试高频、也是线上高频 bug）：
1. `Access-Control-Allow-Origin` **不能是 `*`**，必须回显具体 Origin。
2. 必须 `Access-Control-Allow-Credentials: true`，且前端 `fetch` 要写 `credentials: ''include''`（XHR 是 `withCredentials = true`）。
所以"多 Origin 共享一套配置"必须**按 Origin 动态回显并加 Vary: Origin**，否则缓存会把 A 站的响应头给 B 站用，导致偶发跨域失败——这个坑很隐蔽。

**工程方案对比**：
- **开发环境**：devServer proxy（本项目 Next.js 的 `/api` rewrite）或 Vite `server.proxy`。代理是服务端行为，浏览器看到的是同源，最干净。
- **生产**：把前后端放同一域名下的不同路径，由 Nginx/网关分流（`/api` → 后端），从根上消除跨域；跨子域用 `document.domain` 已废弃，改用**共享顶级域 Cookie**（`Domain=.example.com`）或后端下发 token。
- **网关统一配 CORS**：比每个服务各自配好，避免重复的 `Allow-*` 头和 OPTIONS 漏配。
- JSONP 只支持 GET、需要全局回调函数、有 XSS 面，**已经淘汰**，答题时明确说不用它。

**顺带说 CSRF**：跨域和 CSRF 是两回事。CSRF 是浏览器自动带上 Cookie 导致被冒用，防御是 `SameSite=Lax/Strict` + CSRF Token + 校验 Origin/Referer；而 CORS 是"允许不允许读"。把 CORS 当 CSRF 防御手段是常见误区（CORS 不阻止请求发出）。', 2, '答题提纲：
- 同源=协议+主机+端口；是浏览器行为，服务端调用不受限
- 跨域(origin) ≠ 跨站(SameSite 管的是跨站)
- 简单请求不预检，浏览器在响应阶段拦截（服务端已执行）
- 预检是 OPTIONS + Request-Method/Headers，Max-Age 必须设
- 带凭证时 Allow-Origin 不能是 *，且要 Allow-Credentials + 前端 credentials:include
- 多 Origin 要动态回显并加 Vary: Origin
- 生产首选同域名反向代理，网关统一配 CORS；JSONP 已淘汰

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？', 1, NOW(), NOW(), 0),
(457, 'Cookie、Session 与 JWT', 'Cookie、Session、Token(JWT) 有什么区别？登录态怎么设计？', '["HTTP", "认证"]', '**三者不是并列关系**：Cookie 是**浏览器侧的存储载体**，Session 是**服务端存储的会话状态**，JWT 是**自包含的令牌格式**。用 Cookie 传 Session ID，也可以用 Cookie 传 JWT。

**Cookie 要点**：
- 属性：`Domain`（默认当前 host，设 `.example.com` 则子域共享）、`Path`、`Expires/Max-Age`（有=持久 Cookie，无=会话 Cookie，关浏览器即清）、`Secure`（仅 HTTPS）、`HttpOnly`（**JS 读不到，防 XSS 窃取**）、`SameSite`（Lax 默认/Strict/None 必须配 Secure）。
- 大小约 4KB、每个域数量受限，所以**别往里塞业务数据**，只放标识。
- 每个同域请求都会自动带上 → 静态资源域名要清掉 Cookie（或用独立域名/CDN），否则白白增加带宽并绕过 CDN。

**Session（服务端有状态）**：登录后服务端生成 sessionId 存进 Redis/内存，把 id 通过 Cookie 给浏览器；每次请求查存储。
- 优点：**可控**，能踢人下线、能立即失效、能记录在线状态。
- 缺点：要维护存储（Redis 高可用成为登录依赖）、集群要共享 Session（Redis 或粘性会话）、每次请求多一次 Redis 读。

**JWT（无状态自包含）**：`header.payload.signature` 三段 base64url，签名保证不被篡改。
```
header  {"alg":"RS256","typ":"JWT"}
payload {"sub":"10086","exp":1790000000,"iat":...,"roles":[...]}   # 注意：只是编码不是加密，任何人可读
sig     签名（HS256 对称密钥 / RS256 私钥，公钥验证）
```
- 优点：服务端不存状态，天然适合水平扩展和多服务校验；签名即可验证。
- 缺点与坑（这些才是重点）：
  1. **无法主动失效**。改了密码、封了号，已签发的 token 在过期前一直有效。解法：短 TTL（15~30 分钟）+ refresh token 轮换，或维护黑名单（Redis 存已注销 jti，等于把状态又请回来了）。
  2. **`alg: none` 攻击**：早期库会接受不验签的 none 算法。必须服务端固定期望算法。
  3. **HS256 与 RS256 混淆攻击**：把公钥当对称密钥去验 HMAC。解决是禁止算法降级。
  4. payload 别放敏感信息，且**别放会变的东西**（权限、昵称），否则改一次要全端重登。
  5. token 放 localStorage 会被 XSS 直接读走；放 HttpOnly Cookie 又需要 CSRF 防护。**没有免费的午餐**：HttpOnly + SameSite=Lax/Strict + CSRF Token 是更稳的组合。

**登录态设计的实用结论**（本项目走的就是这条）：
- **单体/少服务**：Sa-Token 或 Spring Session + Redis，token 存 Redis，功能完整（踢人、续期、单点登录）成本最低。Sa-Token 默认 `is-concurrent=false` 还能实现"同账号只允许一处登录"。
- **多服务/跨端/开放平台**：JWT 做**访问令牌**（各服务本地验签，不依赖中心），配一个短 TTL + 一个 refresh token 走服务端存储；对外还要考虑 OAuth2 授权码模式 + PKCE。
- **混合**：网关统一验 JWT，内部服务通过 header 传身份，业务侧不再关心认证。

一句话总结：**要"能立刻作废"就用服务端 Session；要"能水平扩展"就用 JWT；生产上通常是两者结合**（JWT 短期访问 + 服务端存储的刷新/黑名单）。', 2, '答题提纲：
- 三者不同层：Cookie 载体、Session 服务端状态、JWT 令牌格式
- Cookie 关键属性 HttpOnly/Secure/SameSite/Domain，4KB 且自动携带
- Session 可控可踢人，但要共享存储、每请求一次读
- JWT 三段 base64url + 签名，payload 只编码不加密
- JWT 四大坑：无法主动失效、alg none、HS/RS 混淆、payload 放会变的数据
- 放 localStorage 怕 XSS，放 Cookie 要防 CSRF
- 选型：单体用服务端 Session（Sa-Token），多服务用短 JWT + refresh + 黑名单

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？', 1, NOW(), NOW(), 0),
(458, 'HTTPS 握手过程', 'HTTPS 是怎么建立信任并加密的？TLS 1.2 和 1.3 有什么区别？', '["HTTPS 与安全", "TLS", "安全"]', '**要解决的两个问题**：① 怎么在不安全的信道上协商出只有双方知道的对称密钥（且确认对端身份）；② 为什么不全用非对称加密（慢 1~2 个数量级，且大数据量开销大）。答案是**非对称做密钥协商和身份认证，对称做数据加密，AEAD 保证完整性**。

**TLS 1.2 完整握手（RSA 密钥交换版，2 RTT）**：
```
C→S  ClientHello：支持的版本与密码套件、随机数 Rc、SNI（明文，用来选证书）
S→C  ServerHello：选定套件、随机数 Rs、证书链、（ECDHE 时）服务器密钥交换参数 + 签名
C→S  验证证书 → ClientKeyExchange（客户端的 ECDHE 公钥 / 或 RSA 预主密钥）
C→S  ChangeCipherSpec + Finished（用协商出的密钥哈希，验证握手未被篡改）
S→C  ChangeCipherSpec + Finished
```
随机数 Rc/Rs 加上 pre-master 生成会话密钥，保证同一主密钥每次不同。**Finished 这一步是关键**：它证明"我算出的密钥和对端一致"，并且握手报文没被中间人改过（否则套件降级攻击会生效）。

**证书链怎么建立信任**：
```
站点证书（含公钥、SAN 域名列表，由中间 CA 签名）
  ← 中间 CA 证书（由根 CA 签名）
    ← 根 CA 证书（操作系统/浏览器内置信任库，自签名）
```
校验四件事：签名逐级可验、未过期、**SAN 域名匹配**（不是 CN，早就不看 CN 了）、未被吊销（CRL 列表 / OCSP 查询 / **OCSP Stapling**——服务器把 CA 的时效应答缓存好随握手下发，省一次对外查询，这是生产必开项）。

**TLS 1.3 的四类改进**（面试重点）：
1. **1-RTT**：ClientHello 里就带 `key_share`（直接猜一个曲线，如 X25519），服务端回一次就完成协商；猜错再补一轮。
2. **会话恢复 0-RTT**：用 PSK 时第一个包就能带数据。代价是 **0-RTT 报文可被重放**（它不保证前向唯一性），所以只允许幂等请求走 0-RTT，服务端要做一次性 token 去重。
3. **密码套件大幅精简**：只保留 AEAD（AES-GCM / ChaCha20-Poly1305）+ (EC)DHE 密钥交换，**去掉 RSA 密钥交换和 CBC**，因此**前向保密成为默认**（私钥泄露也无法解密历史流量）。
4. **握手更早加密**：证书之后的报文（含证书本身）已加密，但 **SNI 仍明文**（所以有 ECH/ESNI 用加密 SNI 来解决监听域名的问题，Chrome 已默认启用 ECH）。
5. 密钥派生换成 HKDF-Extract/Expand，握手消息哈希统一。

**常见追问**：
- **中间人怎么防**：攻击者用自签证书冒充站点 + DNS 劫持/ARP 欺骗。防线是证书必须由受信 CA 签发（浏览器校验链）、HSTS（强制 https 且禁止降级，见对应条目）、证书锁定（App 端 pinning）、以及 CA 本身的透明度日志 CT。
- **HTTPS 就不安全了吗**：它只保护传输，不保护内容不被服务端滥用；且加密的是**内容**，域名（SNI 在 1.3 之前）、包大小和时间模式仍可被观测（所以有流量分析攻击）。
- **性能开销在哪**：握手 RTT 和 CPU（非对称运算）。缓解：会话复用（session ticket）、TLS 1.3 一轮、OCSP Stapling、keep-alive 长连接、把 TLS 终结在离用户近的 CDN/LB（回源走内网明文或 mTLS）。
- **mTLS**：双向证书校验，服务间零信任的常见做法（Istio/Envoy 默认形态），代价是证书分发与轮换必须自动化。', 2, '答题提纲：
- 非对称协商密钥+认证身份，对称加密数据，AEAD 保完整性
- TLS1.2 两 RTT：ClientHello→证书+密钥交换参数→ClientKeyExchange→双向 Finished
- Finished 用于证明密钥一致且握手未被篡改
- 证书链：站点←中间 CA←内置根；校验签名/有效期/SAN 域名/吊销（OCSP Stapling）
- TLS1.3：1-RTT、0-RTT 恢复（有重放风险）、只留 AEAD+DHE 默认前向保密、证书后加密但 SNI 仍明文
- SNI 明文与 ECH、中间人防御、TLS 终结在边缘的性能收益

同主题高频追问：
- HSTS 解决什么问题？XSS、CSRF、点击劫持分别怎么防？
- 对称加密和非对称加密的区别？实际怎么配合使用？
- HTTPS 的证书是怎么被验证的？中间人攻击如何防？证书固定是什么？', 1, NOW(), NOW(), 0),
(459, 'HSTS 与常见 Web 攻击', 'HSTS 解决什么问题？XSS、CSRF、点击劫持分别怎么防？', '["HTTPS 与安全", "安全", "HTTP"]', '**HSTS（Strict-Transport-Security）**
问题场景：用户输入 `example.com`（http），服务端 301 到 https。这第一次明文请求可被**SSL stripping**（中间人拦下重定向，全程与用户保持 http、自己用 https 连源站）劫持。
```
Strict-Transport-Security: max-age=31536000; includeSubDomains; preload
```
浏览器收到后在有效期内**直接本地把 http 升级为 https**，连第一次明文请求都不发。`preload` 是提交到浏览器内置列表（要求更严：必须含子域、长 max-age），连首次访问都安全。注意：**HSTS 一旦下发很难撤回**（用户浏览器记住了），上之前要确保所有子域都支持 HTTPS；且它只对访问过 HTTPS 的浏览器有效。

**XSS（跨站脚本）——注入的是"代码"，危害是拿身份**
- 三类：存储型（评论/富文本入库后所有访客中招，最严重）、反射型（URL 参数回显）、DOM 型（前端 `innerHTML`/`eval`/`v-html` 拼接，后端无责）。
- 防御是**分层**的：
  1. **输出编码**才是根本，且要按上下文编码（HTML 实体 / 属性 / JS / URL 各有不同规则）。`<script>` 里插入用户数据时 HTML 实体转义无效，必须 JS 转义。
  2. 富文本用**白名单**净化（DOMPurify），别用黑名单正则——总有绕过。
  3. **CSP**：`Content-Security-Policy: default-src ''self''`，禁内联脚本（不用 `''unsafe-inline''`），配合 nonce/hash；`report-uri` 收集违规。它能兜住大部分 XSS。
  4. Cookie 加 `HttpOnly`（偷不到会话）、`Secure`+`SameSite`；敏感操作二次验证。
  5. 前端框架本身是防线：React/Vue 的文本插值默认转义，但 `dangerouslySetInnerHTML`/`v-html` 是显式放弃保护。

**CSRF（跨站请求伪造）——冒用的是"浏览器自动带凭证"这个行为**
- 成因：浏览器对目标域**自动附 Cookie**（且简单请求在服务端已经执行，只是响应被 CORS 拦）。攻击页面 `form.submit()` 一个 POST 到 `example.com/transfer`。
- 防御优先级：
  1. **`SameSite=Lax`（现代浏览器默认）** 挡住大部分跨站 POST；`Strict` 更严但会影响正常的从外部链接跳入。
  2. **CSRF Token**：服务端下发随机值（存 Session），表单/请求头带回并比对。注意 token 要**每次不同且与用户绑定**。
  3. 校验 `Origin`/`Referer`（简单但 Referer 可能被隐私策略剥掉，不能单独依赖）。
  4. **不接受 GET 做写操作**（否则 `<img src="/transfer?...">` 就够了）。
  5. 关键操作二次确认（短信码/密码）——对付自动化攻击的最终兜底。
- 一句话区分：**XSS 是"我偷到你的身份"，CSRF 是"我借你的身份办事"**；XSS 可以顺带完成 CSRF（拿到页面里的 token），所以两者要一起防。

**点击劫持**：`<iframe>` 透明覆盖在诱饵按钮上。防御 `X-Frame-Options: DENY/SAMEORIGIN`，或 CSP `frame-ancestors ''self''`（后者更细粒度，是首选）。

**其他常问**：
- **SQL 注入**：参数化查询（MyBatis 用 `#{}` 而不是 `${}`，后者是字符串拼接），最小权限账号，输入长度/类型校验，WAF 兜底。
- **越权**：水平越权（改 userId 看别人数据）比注入更常见——**每个请求都要校验数据归属**，不能只靠前端隐藏按钮。
- **文件上传**：校验真实类型（魔数）不只扩展名、存储与执行路径分离、重命名、限制大小、关闭目录执行权限。
- **开放重定向**：`?url=` 直接跳外部站做钓鱼，要白名单域名校验。', 2, '答题提纲：
- HSTS 让浏览器本地把 http 升 https，防 SSL stripping；preload 覆盖首次访问；撤回困难
- XSS 防分层：按上下文输出编码 + 白名单净化 + CSP + HttpOnly Cookie
- CSRF 防分层：SameSite + CSRF Token + Origin 校验 + 不用 GET 写 + 二次确认
- 一句话区分：XSS 偷身份，CSRF 借身份
- 点击劫持用 CSP frame-ancestors（优于 X-Frame-Options）
- 越权比注入更常见：每请求校验数据归属

同主题高频追问：
- HTTPS 是怎么建立信任并加密的？TLS 1.2 和 1.3 有什么区别？
- 对称加密和非对称加密的区别？实际怎么配合使用？
- HTTPS 的证书是怎么被验证的？中间人攻击如何防？证书固定是什么？', 1, NOW(), NOW(), 0),
(460, '对称与非对称加密', '对称加密和非对称加密的区别？实际怎么配合使用？', '["HTTPS 与安全", "加密", "基础"]', '**对称加密**：加解密同一把密钥。快（硬件 AES-NI 下 GB/s 级），但**密钥怎么安全地交给对方**是全部难题。现代只用 AES-GCM / ChaCha20-Poly1305 这类 AEAD（同时保证机密性和完整性），**不要用 ECB**（相同明文块产生相同密文，图案会泄露，那张著名的 ECB 企鹅图就是证据），CBC 也需要额外 HMAC 且不抗篡改。

**非对称加密**：公钥加密、私钥解密（或私钥签名、公钥验签）。解决了分发问题，但慢 1~2 个数量级、密文有长度限制（RSA-2048 一次最多 245 字节），所以**只用来处理小数据：密钥协商和签名**。RSA 正在被 **ECDHE / X25519（椭圆曲线）** 取代——同安全强度下密钥短得多（256 位 ECDH ≈ 3072 位 RSA）。

**实际配合（混合加密）**：
```
1) 非对称/ECDHE 协商出一个临时的会话密钥（对称）
2) 后续所有数据用这个会话密钥做 AEAD 加密
3) 身份靠证书（公钥 + CA 签名）证明
```
这就是 TLS 的结构。签名和加密是两件事，别混：
- **加密**：用对方公钥加密 → 只有对方私钥能解 → 保密性
- **签名**：用自己的私钥对摘要签名 → 任何拿到公钥的人能验 → 完整性 + 来源认证 + 不可否认
- JWT 的 HS256（对称，双方共享密钥，只能内部用）vs RS256（私钥签、公钥验，适合多方验证如开放平台）就是这个区别。

**密码哈希（这是最容易答错的一类）**：存密码**不是加密**，因为不需要还原。要求单向、可验证、抗暴力：
- 用**自适应慢哈希**：bcrypt（本项目用的）、scrypt、Argon2id（推荐，抗 GPU/ASIC）。
- **必须加随机盐**且每用户不同——否则彩虹表一击，且两个用户密码相同会暴露。全局固定盐（老式 MD5(密码+固定盐)）等于没加盐。
- 不要用 MD5/SHA1（已被证伪，且快得适合被暴力破解）；SHA-256 虽然没被破但**太快**，不适合密码存储。
- 别自创"多重哈希"方案（`md5(sha1(pwd))`）：不增加实质安全性，还暴露了实现细节。

**其他常被问到的**：
- **哈希 vs 加密 vs 编码**：编码（Base64/URL 编码）可逆且无密钥，只为传输格式；哈希单向不可逆、同输入同输出，用于完整性/去重；加密可逆但需密钥，用于保密。Base64 不是加密这句话几乎年年考。
- **HMAC**：带密钥的哈希，用于接口签名（`sign = HMAC-SHA256(sortedParams + timestamp + nonce, secret)`）防篡改和防重放（timestamp 限窗口 + nonce 去重）。开放 API 标配。
- **前向保密（PFS）**：临时 ECDHE 每次会话用新密钥，长期私钥泄露也解不开历史流量。TLS 1.3 强制。', 1, '答题提纲：
- 对称快但密钥分发难；只用 AEAD（AES-GCM/ChaCha20），禁 ECB
- 非对称慢、有长度限制，只做密钥协商和签名
- 混合加密：非对称协商会话密钥，对称加密数据，证书证明身份
- 加密用对方公钥（保密），签名用自己私钥（认证+不可否认）
- HS256 对称共享密钥 vs RS256 私钥签公钥验
- 密码存储用 bcrypt/Argon2id + 每用户随机盐，不是加密而是单向验证
- 编码≠加密≠哈希，Base64 不是加密
- 前向保密靠临时 ECDHE，TLS1.3 强制

同主题高频追问：
- HTTPS 是怎么建立信任并加密的？TLS 1.2 和 1.3 有什么区别？
- HSTS 解决什么问题？XSS、CSRF、点击劫持分别怎么防？
- HTTPS 的证书是怎么被验证的？中间人攻击如何防？证书固定是什么？', 1, NOW(), NOW(), 0),
(461, 'DNS 解析过程', 'DNS 解析的完整过程是怎样的？TTL 和 DNS 劫持怎么处理？', '["DNS 与 CDN", "DNS", "网络"]', '**分层权威结构 + 递归查询**：根（13 组，任播）→ 顶级域（.com/.cn）→ 权威域名服务器。客户端只跟**本地 DNS**（LDNS）说话，剩下的递归由它做。

**完整链路（逐级缓存，命中即返回）**：
```
浏览器 DNS 缓存 → 操作系统缓存 → hosts 文件 → LDNS（运营商/公司内网/公共 DNS）
  ├─ LDNS 命中 → 直接返回
  └─ 未命中：LDNS → 根（拿到 .com 的 NS）→ .com（拿到 example.com 的 NS）
             → 权威服务器（拿到 A/AAAA 记录）→ 按 TTL 缓存后返回
```
查询类型：客户端到 LDNS 是**递归**（你给我最终答案），LDNS 到各级是**迭代**（你告诉我下一步问谁）。

**记录类型要知道有哪些**：`A`/`AAAA`（IPv4/IPv6）、`CNAME`（别名，CDN 就是靠把主域 CNAME 到 CDN 域）、`NS`（该域的权威）、`MX`（邮件）、`TXT`（SPF/域名验证/DKIM）、`SOA`（区域主信息，含最小 TTL）、`SRV`（服务发现，XMPP/早期 SIP 用）。**注意 CNAME 不能和记录共存**：一个名字一旦是 CNAME，就不能再有同名的 A/TXT——所以根域（要放 TXT 做 SPF）通常没法用 CNAME 指到 CDN，这是很多接 CDN 的人第一次会撞的坑，得用 ALIAS/ANAME 这类由 DNS 服务商在解析时展平的记录。

**TTL 的两面性**：TTL 短 → 切换快（故障切流、机房迁移），但查询量大、LDNS 压力大；TTL 长 → 解析快、省，但变更生效慢。**并且 TTL 不可全信**：很多公共 DNS 会无视过小（<60s）的 TTL 自行延长缓存，Java 客户端更特殊——`networkaddress.cache.ttl`（SecurityManager 存在时默认永久缓存！）和 `networkaddress.cache.negative.ttl`（失败默认缓存 10 秒），这会让"DNS 已经切了但 Java 进程还在打老 IP"，是发布故障的经典成因。

**DNS 劫持与污染，以及对策**：
- 形式：LDNS 被篡改返回假 IP（运营商劫持塞广告/流量分成）、递归服务器缓存投毒、本地 hosts 被改。
- 对策：
  1. **HTTPDNS**：客户端直接通过 HTTPS 向服务商（阿里/腾讯/Cloudflare）查询解析结果，**绕过 LDNS**，同时能拿到按客户端真实出口 IP 的精准调度（移动网络下 CDN 定位准得多）。代价是要自己实现解析缓存和 IP 直连（Host 头/SNI 要设对，否则证书校验失败）。
  2. **DoH（DNS over HTTPS）/ DoT**：把 DNS 查询本身加密，防中间篡改，浏览器和系统级支持。
  3. **证书兜底**：即使被劫持到假 IP，HTTPS 证书校验（域名 + CA 签名）会失败，所以劫持只能针对 http 或配合伪造证书成功。这说明"上 HTTPS 是对 DNS 劫持最有效的防御"。

**性能优化项**（前端/移动端都问）：`<link rel="dns-prefetch" href="//api.example.com">` 提前解析；`preconnect` 连解析带 TCP+TLS 一起提前做；连接复用避免重复解析；移动端弱网下 DNS 超时是首字节慢的主要来源之一，可配多个 LDNS 并发取最快（happy eyeballs 同时试 IPv4/IPv6）。', 2, '答题提纲：
- 层级：根→顶级域→权威；客户端只和 LDNS 说话
- 缓存链：浏览器→系统/hosts→LDNS→递归查询
- 客户端到 LDNS 递归，LDNS 向上迭代
- 记录类型 A/AAAA/CNAME/NS/TXT/SOA/SRV；CNAME 不能与同名记录共存
- TTL 权衡；Java 的 networkaddress.cache.ttl 可能永久缓存导致切换不生效
- 劫持对策：HTTPDNS 绕 LDNS、DoH/DoT 加密查询、HTTPS 证书校验兜底
- 优化：dns-prefetch/preconnect、连接复用、happy eyeballs

同主题高频追问：
- CDN 是怎么加速的？回源、缓存 key、刷新预热怎么配？', 1, NOW(), NOW(), 0),
(462, 'CDN 原理与缓存策略', 'CDN 是怎么加速的？回源、缓存 key、刷新预热怎么配？', '["DNS 与 CDN", "CDN", "性能"]', '**本质**：把内容复制到离用户最近的边缘节点，用"就近 + 缓存"替代"跨地域回源"。省的不只是延迟，还有源站带宽和源站压力。

**调度怎么做到"就近"**（多数人是模糊点）：
```
用户 → 查 www.example.com → 该记录是 CNAME 到 www.example.com.wscdns.com
     → 权威 DNS（CDN 的 GSLB）收到查询，看的是**LDNS 的出口 IP**（不是用户 IP）
     → 返回该 LDNS 就近的边缘节点 IP
```
所以 CDN 定位精度取决于 LDNS 的位置：用户用了公共 DNS（8.8.8.8）就可能被调度到美国节点；移动网络下 LDNS 与用户不在同一城市时也会偏。**HTTPDNS 或带客户端 IP 的调度接口能修正这一点**。

**缓存命中判定**：
- **缓存 key** 默认是 `scheme + host + URI`。要显式配置哪些查询参数参与 key（`?v=` 参与、`?utm_` 不参与），否则同一资源被参数打散、命中率暴跌，或者反过来**该分开的没分开**（把用户身份参数忽略掉 → 串数据，这是安全事故级别的配置错误）。
- `Vary` 头会让 CDN 按头值分份存储，`Vary: Cookie` 基本等于放弃命中。
- 遵循源站 `Cache-Control`：源站返回 `no-store`/`private` 则不缓存；`max-age` 决定边缘 TTL。很多平台允许"边缘强制 TTL"覆盖源站，**这是个危险实践**（源站以为不缓存，边缘却缓存了带用户数据的响应）。

**回源策略**：
- MISS 时回源，要配 **回源 Host**（源站虚拟主机靠它选站点）、回源超时、回源重试、以及**回源收敛/合并请求**（同一资源大量 MISS 时只放一个请求回源，其余等待——否则瞬间打爆源站，这就是"缓存击穿"在 CDN 层的形态）。
- 状态码缓存：404/5xx 也要设短 TTL，否则每次请求都穿透到源站。
- 源站保护：把源站 IP 藏起来（只允许 CDN 回源网段访问），否则攻击者绕过 CDN 直打源站，前面的加速和防护全部作废。这是接 CDN 最容易漏的一步。

**刷新与预热（两个方向相反的运维动作）**：
- **刷新（purge）**：让边缘节点丢弃缓存，下次回源取新内容。适合发版后清掉旧 HTML。URL 刷新精确但慢，**目录/正则刷新**能批量但风险高（刷错目录等于自杀式回源风暴）。刷新有秒级到分钟级生效延迟，不能当发布依赖。
- **预热（prefetch）**：提前把大文件推到边缘，适合新版本 JS bundle、安装包、视频首发。避免上线瞬间海量 MISS 同时回源。
- **更稳的做法是不刷新**：静态资源文件名带内容 hash（`app.3f8a2c.js`）+ 一年强缓存，HTML 短缓存或不缓存。内容变了文件名就变，天然无缓存失效问题。这是现代前端构建的标准形态，也是"为什么需要 hash"最本质的答案。

**HTTPS 与 CDN**：证书要上传到 CDN（或用平台托管证书），CDN 终结 TLS 后回源可以是 http（内网可信链路）或 https/mTLS。注意 **SNI 和回源 Host 是两件事**：回源 https 时要设回源 SNI，否则源站多站点会返回默认证书。

**动态加速（DCDN）**：静态资源边缘缓存，动态请求走 CDN 内部的**优化路由**（专线/最优路径 + 长连接复用 + TCP 协议优化 + 更激发的 keep-alive），解决"跨地域访问源站慢"。判断要不要用，看是否用户和源站跨大区、以及动态接口占比。', 2, '答题提纲：
- 价值=就近+缓存，省延迟也省源站带宽和压力
- 调度靠 CNAME 到 CDN 权威 + 按 LDNS 出口 IP 返回就近节点，公共 DNS 会调度偏
- 缓存 key 默认 scheme+host+URI，参数参与规则要显式配（漏配会串数据）
- 回源：回源 Host/超时/重试 + 回源收敛防击穿；404/5xx 也要设 TTL
- 源站 IP 必须隐藏，只放行 CDN 回源网段
- 刷新=让边缘丢弃，预热=提前推到边缘，都有延迟不能当发布依赖
- 最优解是文件名 hash + 长缓存，从设计上不需要刷新
- 回源 https 要设回源 SNI；跨地域动态接口考虑 DCDN

同主题高频追问：
- DNS 解析的完整过程是怎样的？TTL 和 DNS 劫持怎么处理？', 1, NOW(), NOW(), 0),
(463, 'WebSocket、SSE 与轮询', 'WebSocket 的握手过程是什么？和 SSE、长轮询怎么选？', '["实时通信", "HTTP"]', '**WebSocket 握手（借 HTTP 升级，之后脱离 HTTP）**：
```
GET /ws/chat HTTP/1.1
Upgrade: websocket
Connection: Upgrade
Sec-WebSocket-Key: <客户端随机 base64 值>
Sec-WebSocket-Version: 13
---
HTTP/1.1 101 Switching Protocols
Upgrade: websocket
Connection: Upgrade
Sec-WebSocket-Accept: base64(SHA1(key + "258EAFA5-...GUID"))
```
那个固定 GUID 的作用是**防止服务端误响应**（不是安全机制）：只有真的实现了协议的服务器才会拼出正确的 Accept 值。握手完成后 TCP 连接保持，改用**帧**（frame）通信：opcode 区分 text/binary/ping/pong/close，客户端帧必须掩码（防中间设备误解析），服务端帧不掩码；有分片（FIN 位）支持大消息。

**关键特性与坑**：
- **不受同源策略限制**（WebSocket 没有跨域概念），所以**必须服务端自己校验 Origin 头**，否则任何站点都能连上你的 ws 端点（带着 Cookie 自动认证）——这是真实的高频漏洞。
- 没有 HTTP 那套缓存/代理语义，经过 LB/网关要确认支持 Upgrade（Nginx 要配 `proxy_set_header Upgrade $http_upgrade; proxy_connection "upgrade";` 且 `proxy_http_version 1.1`），否则连接会被静默断开。
- 空闲会被中间设备切断 → **必须心跳**（ping/pong 帧，间隔小于最短超时，见对应条目）。
- **集群下怎么广播**：用户 A 连在实例 1、B 连在实例 2，服务端要给 B 推消息。方案：① 粘滞会话 + 路由表（记录 userId→实例，跨实例经 MQ/Redis Pub/Sub 转发）；② **Redis Pub/Sub 广播 + 各实例只发自己持有的连接**（最简单，缺点是无持久化、掉线丢消息）；③ Redis Stream / MQ 做持久化投递 + 客户端重连补历史（按 seq 拉增量）。生产上通常 ②+③：实时走广播，可靠性靠序号补偿。
- 断线重连要**指数退避 + 抖动**，并且重连后要能补齐断连期间的消息（客户端记住 lastSeq，服务端按 seq 重放）。

**四种方案对比（选型是这题的落点）**：
| 方案 | 方向 | 通道 | 复杂度 | 适用 |
|---|---|---|---|---|
| 短轮询 | 拉 | HTTP | 最低，99% 请求是空的 | 数据变化极慢、容忍延迟 |
| 长轮询 | 拉 | HTTP（挂住到有新数据） | 中，服务端要挂连接 | 老环境兼容、消息稀疏 |
| **SSE** | 服务端→客户端单向 | 普通 HTTP（`text/event-stream`） | 低，浏览器原生自动重连 + `Last-Event-ID` 续传 | 通知流、进度推送、**LLM 流式输出** |
| **WebSocket** | 双向 | 独立协议（ws/wss） | 高，要自己管心跳/重连/集群 | 协同编辑、IM、游戏、实时行情 |

**为什么 LLM 对话普遍用 SSE 而不是 WebSocket**：单向输出够用、走标准 HTTP（现有网关/鉴权/日志/重试全复用）、天然带 `text/event-stream` 分块语义、浏览器端 `EventSource` 自带重连；而且不需要维护长连接集群状态。反过来，需要"用户中途打断、双向传参、多路复用"才值得上 WebSocket。

**移动端补充**：App 切后台后系统会冻结 socket，回前台要主动检测并重建连接（不能等心跳超时）；`wss` 是必须的，部分运营商网络会干扰明文 ws。', 2, '答题提纲：
- 握手借 HTTP Upgrade，101 切换；Sec-WebSocket-Accept=SHA1(key+GUID) 防误响应
- 之后是帧协议：opcode 区分类型、客户端帧必须掩码、支持分片
- WebSocket 不受同源限制 → 服务端必须校验 Origin（高频漏洞）
- 经 LB 要配 Upgrade 透传；空闲要心跳（间隔小于最短超时）
- 集群广播：粘滞+路由表 / Redis Pub/Sub / Stream+seq 补偿
- 断线重连指数退避+抖动，重连后按 lastSeq 补消息
- 选型：单向通知用 SSE（LLM 流式即此），双向高频交互才 WebSocket
- 移动端切后台会冻结 socket，回前台要主动重连', 1, NOW(), NOW(), 0),
(464, 'TCP 重传：超时与快速', 'TCP 的重传机制是怎么工作的？超时重传和快速重传有什么区别？', '["TCP/IP", "重传", "RTO", "SACK", "快速重传"]', '先把结论放前面：**TCP 不能只靠超时重传，否则会退化成"每丢一包就等一个 RTT"**，所以现代实现用"3 个重复 ACK 触发快速重传 + SACK 精确选择重传"把丢包恢复压到亚 RTT 级。

### 1. 超时重传（RTO）
每个已发送但未被确认的段都有一个重传定时器。RTO 不是拍脑袋的常数，而是按这条连接的 RTT 动态算的：

- 用 **SRTT（平滑 RTT）** 做加权平均，α 通常取 1/8；再用 **RTTV（RTT 波动）** 做偏差跟踪，β 取 1/4。
- Linux 现行实现（RFC 6298）：`SRTT = (1-K)·SRTT + K·R`，`RTTV = (1-K)·RTTV + K·|SRTT-R|`，`RTO = SRTT + 4·RTTV`，并受下限（Linux 最小 200ms）和上限约束。
- **超时后 RTO 指数退避**（翻倍），并且**拥塞窗口直接砍回 1 个 MSS**，进入慢启动——这就是"超时"比"重复 ACK"代价大得多的原因：超时意味着网络可能已经断了，而重复 ACK 说明包还在往后走。

RTO 的坑：`SRTT = SRTT/2 + RTT/2`（旧算法）会因 **Karn 算法**问题失真——重传的包被确认时无法判断确认的是原始包还是重传包，所以不能用它更新 RTT 样本。

### 2. 快速重传
接收方每收到一个失序包，就**对最后一个连续字节再发一个重复 ACK**。发送方收到 3 个重复 ACK（即第 4 个相同 ACK）判定该段丢失，立即重传，不等定时器。

- 拥塞窗口不是砍到 1，而是**减半**（TCP Reno），进入**拥塞避免**而非慢启动，因此恢复快得多。
- 阈值 3 是个折中：设 1 会把正常乱序当丢包（多发无用包），设太大恢复慢。乱序在高带宽/多路径网络里很常见，这也是后来 SACK 出现的原因。

### 3. SACK / DSACK
纯快速重传只能让发送方推断"ACK 号之后的第一个段丢了"，如果一次突发丢多个段，只能靠 RTO 兜底，极端情况退化为"一个 RTT 重传一个段"。

- **SACK（RFC 2018）**：接收方在选项里告诉发送方"我收到了哪些不连续的块"，发送方一次把洞全补上。前提是 TCP 选项里有 `tcp_sack`（Linux 默认开，Windows 在 TCP 1321 补丁后默认开）。
- **DSACK（RFC 2883）**：告诉发送方"这个段我重复收到了"，用来识别**虚假重传**（ACK 丢失导致发送方误重传），可据此修正 RTT 估计。
- Linux 还有 **F-RTO**：判断"这到底是真丢包还是 ACK 被丢了"，避免拥塞窗口被无谓砍半。

### 4. 重传定时器与延迟 ACK 互相放大
上一题说过：延迟 ACK 定时器 40ms + RTO 下限 200ms 会让小包请求延迟明显上升。反过来，**接收端 ACK 丢失会让发送端误判丢包并重传**，造成带宽浪费，严重时上层看到"同一个请求收到两次"——所以幂等设计在网络层不是可选项。

### 面试加分点
- 判断依据：抓包里如果看到连续重复 ACK 后紧跟重传 → 快速重传；如果看到间隔约一个 RTO 的重传 → 超时重传，说明这条链路丢包严重或 ACK 回不来。
- 拥塞窗口在两种情况下的差别（1 个 MSS vs 减半）是"网络断了 vs 只是丢包"的信号。
- 高吞吐场景（跨机房大文件、10G 网）会碰到 **RTO 下限（200ms）远小于 RTT×BDP** 导致吞吐塌陷的问题，需要用 `tcp_retries2` 和 BBR 之类的方案调优。', 2, '答题提纲：
- RTO 由 SRTT+4·RTTV 动态计算，有 200ms 下限；超时后指数退避
- 超时重传把 cwnd 砍到 1 走慢启动，代价大
- 3 个重复 ACK 触发快速重传，cwnd 减半进拥塞避免
- SACK 让一次突发丢多包能一趟补齐；DSACK 识别虚假重传
- 抓包区分：连续重复 ACK 后重传=快速重传；隔一个 RTO 的重传=超时重传
- ACK 丢失会引起重传 → 上层必须幂等

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(465, '流量控制 vs 拥塞控制', '流量控制和拥塞控制有什么区别？零窗口探测和糊涂窗口综合征是什么？', '["TCP/IP", "流量控制", "拥塞控制", "窗口"]', '这两个概念名字都带"窗口"，但**保护对象完全不同**，混起来讲是最常见的失分点：

| | 流量控制 | 拥塞控制 |
|---|---|---|
| 保护谁 | **接收方**别被淹没 | **网络**别被打垮 |
| 依据 | 接收方通告的 rwnd（ACK 里的 window 字段） | 发送方自己估计的 cwnd |
| 谁调整 | 接收方 | 发送方 |
| 实际发送上限 | `min(rwnd, cwnd)` | 同左 |

### 1. 流量控制细节
接收方在 ACK 里带自己能再接收的字节数。三个必须知道的工程问题：

- **窗口缩放（Window Scale）**：header 里 window 是 16 位，最大 65535 字节。高带宽×高延迟（如跨洋 10G）需要的 BDP 远超 64KB，所以在三次握手时用 `WS` 选项协商左移位数（最大 14 位，即约 1GB 窗口）。**注意：窗口缩放只在 SYN 阶段协商，中途改不了**，这也是"连接复用好过反复新建连接"的原因之一。
- **零窗口探测（Zero Window probing）**：接收方通告 0 后，发送方不能干等——它要定期发只有 1 字节的小探针（window probe），万一接收方那个"窗口恢复了"的 ACK 丢了，靠探针重新拿到窗口值。**线上表现**：日志看到 `TCP window update` 后仍卡住，往往就是这个 ACK 丢了。
- **接收缓冲区被应用吃掉的速度**才是 rwnd 的真实来源。Java 里如果 `InputStream.read()` 线程阻塞在业务队列上，rwnd 会一路掉到 0，抓包看到的是"TCP 层正常但吞吐为零"——**这属于应用背压问题，不是网络问题**，很多人会误判。

### 2. 糊涂窗口综合征（SWS）
问题本质：**双方都在产生"远小于 MSS 的低效段"**。
- 发送侧：应用每次 write 1 字节，TCP 就发 1 字节的段 → 40 字节头部传 1 字节数据，浪费 97% 带宽。解法是 **Nagle 算法**（有未确认小包时先攒着）。
- 接收侧：应用每次只消费 1 字节，缓冲区腾出 1 字节就通告窗口 1 → 发送方发 1 字节，循环往复。解法是 **接收方憋着不通告小窗口**，直到能容纳一个完整 MSS，或者缓冲区至少一半空。Linux 的实现会缓存窗口更新，只在窗口增长到 MSS 或超过接收缓冲区 1/4 时才发。

### 3. 拥塞控制（承上一题）
慢启动不是"慢慢来"，而是**指数增长直到达到 ssthresh**，之后转线性拥塞避免。现代默认是 Cubic：`cwnd = cwnd + C·(target - cwnd)·RTT·dt`，在高带宽下比旧的 AIMD 收敛快，但在有损网络（无线、跨洋）会持续冲高丢包，这也是 **BBR**（改用 带宽×RTT 建模而非"丢包=拥塞"）出现的动机。

**一个常被追问的判断**：Cubic 依赖丢包作为拥塞信号，在**随机丢包的链路**（4G、跨大陆专线）上会把吞吐压得很低；BBR 不依赖丢包，吞吐高但公平性差（会和 Cubic 抢带宽）。选哪个取决于链路质量，不是"哪个新用哪个"。', 2, '答题提纲：
- 流量控制护接收方（rwnd，接收方调）；拥塞控制护网络（cwnd，发送方估）；实发 = min(rwnd, cwnd)
- 窗口缩放只在握手协商，16 位不够表示高 BDP
- 零窗口探测：接收方那个恢复 ACK 会丢，靠 1 字节探针救
- 应用读得慢导致 rwnd 掉到 0 = 背压问题，不是网络问题
- SWS 两端都可能有：发送侧 Nagle，接收侧憋窗口到 MSS 才通告
- Cubic 靠丢包判拥塞，有损链路表现差；BBR 靠建模，公平性差

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(466, '连接队列与 SYN 洪水', '什么是半连接队列和全连接队列？SYN 洪水怎么防？', '["TCP/IP", "SYN洪水", "backlog", "连接队列"]', '### 队列模型（Linux）
- **半连接队列（SYN queue）**：收到 SYN、回了 SYN+ACK、还没收到第三次 ACK 的连接，存在这里。大小由 `net.ipv4.tcp_max_syn_backlog` 决定。
- **全连接队列（accept queue）**：握手完成的连接，等应用 `accept()` 取走。长度 = **`min(somaxconn, tcp_backlog)`**（`listen(fd, backlog)` 传的值），应用没 accept 就堆积在这。

**关键差异（很多人答错）**：队列溢出时的默认行为不一样。
- 半连接队列满 → **直接丢弃新 SYN**（客户端会重传 SYN，表现为"连接慢但最终能连上"）。
- 全连接队列满 → 默认 **静默丢弃 ACK**（客户端以为连上了，服务端没记录 → 客户端后续发数据收不到响应，最后 RST；表现为"偶发连接卡住/超时")。设 `net.ipv4.tcp_abort_on_overflow=1` 才会立刻回 RST。

### 怎么确认是哪一层溢出
```bash
# 累计溢出次数（只看增量！绝对值没意义，是开机以来的）
netstat -s | grep -i "listen"     # /proc/net/netstat 的 TcpExtListenOverflows、TcpExtListenDrops
ss -lnt                           # Send-Q=backlog 上限，Recv-Q=当前积压
```
**判读口诀**：`Send-Q` 是队列容量，`Recv-Q` 是当前排队连接数。如果 Recv-Q ≈ Send-Q 且持续增长，说明**应用 accept 不过来**——十有八九是业务线程池打满或连接建立时被同步逻辑（DNS 反解、鉴权、初始化）拖住，这时调大 backlog 只是把问题往后推。

一个真实坑：**Nginx 的 `listen 80;` 默认 backlog 是 -1（用系统默认 somaxconn，旧内核 128）**。在高并发下把它显式写成 `listen 80 backlog=4096;` 并同步调 `net.core.somaxconn`，是标配调优。

### SYN 洪水与 SYN Cookie
攻击者伪造源 IP 发大量 SYN，半连接队列占满 → 正常用户连不上（这就是**资源放大**： attacker 用 1 份带宽消耗你 100 份内存）。

- **SYN Cookie**（`net.ipv4.tcp_syncookies=1`，Linux 默认开）：**不占队列**，把连接状态编码进返回的 ISN（初始序号）里——ISN = 哈希(源IP,端口,目标IP,端口,secret) + 时间因子。收到第三次 ACK 时，用同样方式校验序号里的时间戳。只有校验通过才建立连接。
  - 代价：无法使用窗口缩放、SACK 等握手期协商的选项（Cookie 位数不够），所以是**降级方案而非默认路径**——正常时不用，队列满时才启用。
- 其他缓解：`synack_retries` 减小（默认 5 次重试，降到 2-3 减少半连接驻留时间）；上游设备/云厂商做 SYN 代理；`iptables` 做源限速。

**为什么不能靠"缩短超时"解决**：攻击包的源 IP 是伪造的，那些 SYN-ACK 发出去石沉大海，占位时间完全由 `synack_retries × RTO` 决定，而队列是被打满的，缩超时只是提高"换手率"，攻击者照样打满。真正有效的是**不分配资源**（Cookie）或**在上游过滤**。', 3, '答题提纲：
- 半连接队列=收到 SYN 未收到第三次 ACK；全连接队列=握手完成等 accept
- 溢出行为不同：半连接丢 SYN（客户端重传）；全连接默认静默丢 ACK
- 全连接长度 = min(somaxconn, backlog)，两边都要调
- ss -lnt 的 Recv-Q≈Send-Q 说明应用 accept 不过来，先查业务线程池
- SYN Cookie 把状态编码进 ISN，不占队列，代价是丢掉 WS/SACK 选项
- 缩 synack_retries 治标；有效手段是不分配资源或上游过滤

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(467, 'TIME_WAIT 与 CLOSE_WAIT', '服务器 TIME_WAIT 过多怎么排查和优化？CLOSE_WAIT 堆积说明什么问题？', '["TCP/IP", "TIME_WAIT", "CLOSE_WAIT", "连接状态"]', '先把两个状态的本质讲清楚，因为它们的**归因方向完全相反**——面试和线上排障都靠这一点。

### TIME_WAIT：主动关闭方的正常状态
- 谁进入：**先发 FIN 的一方**。客户端做短连接时是客户端积累 TIME_WAIT；服务端主动关连接（或无 keep-alive 时服务端超时关闭）就是服务端积累。
- 为什么要等 2MSL：① 最后一个 ACK 可能丢失，需要能重发（否则对端停在 LAST_ACK 永远收不到确认）；② 让本连接的旧报文在网络中消散，避免**相同四元组的新连接**收到上一个连接的迟到包（序号复用问题）。

**先问"正常不正常"再谈优化**：
- 高 QPS 短连接服务，TIME_WAIT 数万是**数学必然**（每秒新连接数 × 60s），不是故障。
- 危险信号是：**TIME_WAIT 端口耗尽**。出向连接的四元组里"本地端口"是有限的（默认 `ip_local_port_range` 约 32768-60999，即每个目标 IP:Port 只能约 2.8 万条），超了就会 `bind: Cannot assign requested address`。

**排查（只看增量，别看绝对值）**
```bash
ss -s                                   # 总量概览
ss -ant | awk ''{print $1}'' | sort | uniq -c   # 各状态计数
sar -n SOCF 1                           # 每秒新建连接速率，判断是不是短连接太多
```

**优化按性价比排序**
1. **上连接池 / keep-alive**（根治）。HTTP 场景把短连接改成复用，TIME_WAIT 直接掉一个数量级。这永远是第一选择。
2. **让对端先关**：谁主动关谁背 TIME_WAIT。如果服务端是发起方又高并发，考虑让客户端超时关闭（服务端配置 `tcp_fin_timeout` 只影响 LAST_ACK，不影响 TIME_WAIT 时长，这点常被答错——**TIME_WAIT 的 2MSL 是硬编码的 60s，不能调**）。
3. `net.ipv4.tcp_tw_reuse=1`：**只对出向连接（客户端）有效**，且依赖 TCP timestamp 才能安全复用（内核会用时间戳拒绝旧包）。这是合法的，Linux 内核在 4.12 之后**移除了 `tcp_tw_recycle`**（它按"对端 IP"维护时间戳，在 NAT 后面一堆设备时钟不同时会造成大面积连接被拒——这是个著名事故，务必别在面试里推荐它）。
4. 扩大端口范围、多源 IP、多目标端口。

### CLOSE_WAIT：应用没调 close()
CLOSE_WAIT = 收到对端 FIN、已回 ACK，**等本端应用主动 close**。它堆积只有一种解释：**代码里没有关闭 socket**，这是 bug 不是配置问题。

典型成因：
- 拿到 `InputStream`/`Connection` 后异常路径没关（没有 try-with-resources / finally）。
- 自己实现 HTTP 客户端时，只处理了正常响应，收到对端 FIN 后没有关闭输出流。
- 连接池泄漏：借出后没归还，池里的连接被对端关掉后停在 CLOSE_WAIT。
- 框架层：线程被死锁/阻塞，来不及走关闭逻辑。

**定位手法**（这是真正的加分项）：
```bash
ss -antp | grep CLOSE-WAIT    # -p 直接拿到持有连接的 pid 和 fd
ls -l /proc/<pid>/fd | grep socket | wc -l
jstack <pid>                  # 看是不是一堆线程卡在业务逻辑里没退出
```
配合 `lsof -p <pid>` 找到 fd，再用 `ss -antp` 对上四元组，就能看到"对端是谁、什么时候关的"。**看到 CLOSE_WAIT 堆积就去看代码和资源释放，不要试图靠内核参数解决**——这句话本身就是最合适的结尾。', 3, '答题提纲：
- TIME_WAIT 属于主动关闭方；2MSL=60s 不可调，tcp_fin_timeout 影响的是 LAST_ACK
- 先判断是否端口耗尽（bind: Cannot assign requested address），数万 TIME_WAIT 可能是正常的
- 第一优化永远是连接池/keep-alive；tcp_tw_reuse 只对出向有效且需 timestamp
- tcp_tw_recycle 因 NAT 时钟问题已被内核移除，别推荐
- CLOSE_WAIT 堆积唯一解释是应用没 close()，是代码 bug
- ss -antp 拿 pid/fd → jstack/lsof 定位未关闭的路径

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(468, 'MTU/MSS 与 PMTU 黑洞', 'MTU 和 MSS 有什么区别？路径 MTU 黑洞怎么排查？', '["TCP/IP", "MTU", "MSS", "分片"]', '### 概念层级
- **MTU**：链路层一帧能承载的**最大 IP 包**大小。以太网默认 1500，Wi-Fi 常见 1500，运营商铺设的隧道（GRE/VXLAN/IPsec）会在外面再套头，实际可用更小；**Jumbo Frame 9000** 需要路径上所有设备都支持（交换机、网卡、路由器全部配 9000，否则混用会随机丢大帧）。
- **MSS**：TCP 每段**payload**上限 = MTU − 20（IP 头）− 20（TCP 头）− 选项占用。1500 以太网默认 MSS=1460，有 TCP 选项（时间戳 12 字节 + SACK 最多 40）时会更小。MSS 在三次握手时通过 `MSS` 选项各自声明，实际取较小值（Linux 侧 MSS 常由 `tcp_mss_derive` 从接口 MTU 自动推）。
- **UDP 没有 MSS**，只有 MTU；超过 MTU 的 UDP 会在 IP 层分片（IPv4 中间设备可分片，IPv6 不允许中间分片，只能靠源端 PMTUD）。

### 分片为什么尽量避免
- IPv4 分片**没有重传单个分片**的能力：任何一个分片丢失，整个 IP 包必须重传所有分片。丢包率 p 下，N 个分片的整包成功率是 (1-p)^N，指数恶化。
- 分片包**无法被多数有状态防火墙/NAT 正确处理**（第二个分片没有端口号，规则匹配不上）。
- 分片重组消耗内存，且是**放大攻击**的经典手法（fraggle）。

### 路径 MTU 黑洞（PMTUD black hole）
标准机制：中间链路 MTU 更小时，路由器回 **ICMP "需要分段"**，发送方缩小包。黑洞的形成原因是**这个 ICMP 被防火墙拦掉了**——表现极其隐蔽：

**症状特征（背下来就能一眼定性）**：
- 小请求（登录、心跳、健康检查）**完全正常**；
- 大响应（列表页、文件下载、导出）**卡住或超时**，几秒后收到 RST；
- SSH 能握手但一进 shell 就卡住；HTTPS 能握手（证书大时会失败）；TLS 握手的小 Flight 通、Certificate 那一步大 Flight 不通；
- **单向通**：A ping B 小包通、`ping -s 1472` 不通（1472+28=1500）。

**排查**
```bash
ping -M do -s 1400 target      # Linux：禁止分片探测，逐步二分找临界值
ping -c1 -s 1472 target        # 1472+28=1500；改成 1452 测 1480 边界
traceroute -F target 1472      # 逐跳看哪一跳丢大（macOS/BSD 用 traceroute -F）
ip link show                   # 看本机/隧道接口 MTU（VXLAN 通常要配 1450）
```

**解法**
1. **放行 ICMP type 3 code 4**（"需要分段"）到本端 IP——这是网络组的一句话需求，最正确。
2. 源头缩 MTU：容器/云主机常见做法是把 Pod 网络 MTU 配成 overlay 实际值（VXLAN 环境 Calico 默认从 1440 起算）。**隧道环境下 MTU 配错是"偶发大请求超时"的头号原因**。
3. **TCP MSS 钳制**：在 iptables/nftables 上做 `--clamp-mss-to-pmtu` 或显式 `--set-mss 1360`。对不能改 MTU 的场景（网关、VPN）最有效。
4. **DPLPMTUD（RFC 8899）**：不依赖 ICMP，应用层主动探测包大小并在丢包时回退。QUIC 原生用这套（因为它在 UDP 上，IP 分片被禁止），HTTP/TCP 生态刚开始普及。

**面试常见追问**：为什么 UDP 在容器/K8s 里偶发丢包？——DNS 响应超过 512 字节走 UDP 分片时，只要一个分片丢，整个响应重传；很多 DNS 服务/防火墙直接丢分片包。**解法是开 EDNS(0) 并把 UDP 载荷限制在 1232 或以下，或者客户端直接用 TCP 做 DNS**。', 2, '答题提纲：
- MTU 是链路层能装的 IP 包上限；MSS = MTU-20-20-选项，握手时协商
- IPv4 分片任一分片丢失就要重传整包，成功率按 (1-p)^N 恶化
- 黑洞特征：小包通、大包卡；单向、和端口无关
- ping -M do -s N 二分找临界值；ip link 看接口 MTU
- 解法优先级：放行 ICMP 需分段 > 缩 MTU > clamp-mss-to-pmtu > DPLPMTUD
- VXLAN/隧道环境 MTU 配错是偶发大请求超时的头号原因

同主题高频追问：
- TCP 和 UDP 有什么区别？各自适合什么场景？
- TCP 三次握手的过程是怎样的？为什么两次不行、四次可以吗？
- TCP 为什么要四次挥手？TIME_WAIT 的 2MSL 是干什么的？
- TCP 的滑动窗口和拥塞控制是怎么工作的？两者什么关系？', 1, NOW(), NOW(), 0),
(469, 'ICMP 与 traceroute', 'ping 不通就等于服务不通吗？说说 ICMP 和 traceroute 的原理', '["网络层排障", "ICMP", "traceroute", "排障"]', '### 先给结论
`ping` 不通**不能**证明服务不可达，反之 `ping` 通也**不能**证明服务可用。它们是两个独立的判断，工程里必须分开表述，否则会误导排查（也经常在面试里被追问一句就露馅）。

- ping 不通但服务正常：主机/中间防火墙**禁了 ICMP**（极其常见，云安全组默认不放行 ICMP），或服务商针对 ICMP 限速/黑洞。
- ping 通但服务不通：ICMP 能到达主机，但**目标端口没监听**（Connection refused）、被安全组拦（timeout）、TLS 证书/协议版本不对、应用 hang（TCP 三次握手能成功——因为 backlog 还在——但 accept 后不处理）。

### ICMP 到底是什么
它是**网络层的差错与控制协议**（包在 IP 头里，protocol=1，没有端口概念），主要两类：
- **查询类**：type 8/0（echo request/reply，就是 ping）、type 13/14（时间戳）、type 17/18（地址掩码）。
- **差错报告类**：type 3（目的不可达，带 code：0=网络、1=主机、2=协议、3=端口、4=需要分段……）、type 11（超时，TTL 耗尽，traceroute 靠它）、type 5（重定向）。

关键工程含义：**差错类 ICMP 是 TCP 正常工作的依赖**。上一题说的 PMTU 黑洞就是 type 3 code 4 被拦；type 3 code 10（管理 prohibited）被拦会让"本该立即失败"的连接变成"等超时"。所以"全面禁 ICMP"是很糟糕的策略，**正确做法是只放行 type 3 code 4 和 type 11 到本机，禁掉 echo**（防 ping 泛滥）。

### ping 的实现与常见误读
- 默认是**ICMP echo**，但 `ping` 到本机 127.0.0.1 时 Linux 可能走 raw socket；某些容器/云环境**没给 NET_RAW 权限，ping 直接报 `Operation not permitted`——这跟网络完全无关**，是最容易误判的一类"假故障"。K8s 里排查镜像里 ping 不通时先想这一点。
- ping 的往返包含**对端内核处理**，而 ICMP 优先级在很多设备上低于业务流量，**设备繁忙时 ping 延迟会虚高**。生产上测真实 RTT 应该用 TCP SYN-RTT（`hping3 -S -p 443`）或应用层打点。

### traceroute / mtr 原理
经典 UDP 版：依次发送 TTL=1,2,3… 的探测包，每跳路由器把 TTL 减 1，减到 0 就回 **type 11 超时**（附带路由器接口 IP），于是拿到路径；末跳因目标端口不可达回 **type 3 code 3**，traceroute 据此判断"到终点了"。
- `TCP 版`（`traceroute -T -p 443`）用 SYN 包，**能穿过只放行 443 的防火墙**，是排查"到底哪一跳拦了我"的正确工具。
- **ICMP 版**（`traceroute -I`）在 UDP 被封时可用。
- 现代设备可能**不回 TTL 超时**（为了省 CPU，用数据平面转发），于是出现 `* * *`——**但这不代表包没往前走**，后面几跳出现了就说明包过去了。这是"三颗星"最常见的正确解释。
- 负载均衡路径（ECMP）会让 traceroute 显示"多条路径混排"，此时结论只能看端到端，不能看逐跳。

**mtr 比 traceroute 好在哪**：traceroute 是一次性快照，mtr 持续发并统计每跳的丢包率/抖动。关键读法：**中间某跳有丢包但后面不丢，通常只是该路由器对 ICMP 限速，不是故障**；只有**从某一跳开始到最后一跳持续丢**才是真链路问题。这一条几乎每次追问都会问。

### 实操顺序建议（把上面串成一句能用上的话）
`TCP 层能不能建连（curl -v / nc -zv）` → `端口是否监听（ss -lnt）` → `本机出网有无权限（ping 报 not permitted 是权限不是网络）` → `traceroute -T -p 443 定位哪一跳` → `mtr 看持续丢包`。**ping 只是其中一步，不是结论。**', 1, '答题提纲：
- ping 不通≠服务不通（ICMP 被禁/限速）；ping 通≠服务可用（端口/证书/应用 hang）
- ICMP 是网络层协议，无端口；type 3 差错、type 11 超时
- 全面禁 ICMP 会破坏 PMTUD；应放行 type3 code4 和 type11
- 容器里 ping 报 Operation not permitted 是缺 NET_RAW，与网络无关
- traceroute 靠 TTL 耗尽；-T -p 443 能穿过只放 443 的防火墙
- mtr 中间跳丢包多为 ICMP 限速；持续丢到最后跳才是真故障

同主题高频追问：
- 线上接口偶发超时，怎么从网络层面定位？
- 线上抓包排查网络问题，tcpdump / Wireshark 你怎么用？', 1, NOW(), NOW(), 0),
(470, 'QUIC 与连接迁移', 'QUIC 是基于 UDP 的，它凭什么比 TCP 更可靠？连接迁移怎么回事？', '["HTTP", "QUIC", "HTTP/3", "UDP"]', '面试问这题的考点不是"背 QUIC 优点"，而是**你能不能解释"为什么要在 UDP 上重新实现一遍 TCP"**。答案只有一条：**TCP 在内核里，改不动**。

### 1. 队头阻塞：真正的动机
HTTP/2 在 TCP 上做多路复用，但 TCP 提供的是**字节流的可靠有序**。于是一个流里丢一个包，内核会把后续所有已到达的数据**扣在接收缓冲区不上交**（不能乱序交给用户态），HTTP/2 层虽然能识别"这属于另一个流"，却也拿不到数据——**这就是 H2 在传输层的队头阻塞，是架构级缺陷，不是实现 bug**。

QUIC 把可靠性做到**每个 stream 独立**：包带 `offset`，每个流自己排序，丢一个包只阻塞它自己那条流，其他流照常交付。**这才是"解决了队头阻塞"的准确表述**——不是"因为用了 UDP"，而是"因为把重传/排序的粒度从连接降到了流"。

### 2. 可靠性怎么保证（不靠 TCP）
QUIC 自己实现了完整一套，且比 TCP 更精细：
- 包号（packet number）**严格递增、不复用**——重传的包有新包号，因此 RTT 样本不会像 TCP 那样需要 Karn 算法剔除歧义，**RTT 估计更准**。
- 每个流有自己的 offset + 每个包有 number，ACK 用 **ACK Range（块）** 而不是 3 个重复 ACK，SACK 是原生设计而非补丁。
- 拥塞控制搬到**用户态**：换算法（Cubic/BBR）只要改代码，不用等内核升级——这是 QUIC 最大的工程红利之一。
- 校验用 AEAD（每个包都加密认证），没有明文头部（长期看要做 HPKE），比 TCP 的弱校验更安全。

### 3. 0-RTT / 1-RTT 握手
TLS 1.3 本身是 1-RTT；QUIC 把 **传输握手和加密握手合成一次**：Client 的 Initial 包里就带着 CRYPTO（TLS 握手）帧，服务端回一个包就同时完成路径验证 + 密钥协商 → **首连 1-RTT**。重连时客户端可携带 session ticket，在第一个 flight 里就发应用数据 = **0-RTT**。
- 代价：**0-RTT 数据有重放风险**（服务端无法区分首次和重放的包），所以协议明确要求上层**只对幂等操作使用 0-RTT**，其他必须丢弃或延后。这句话是这题的必答项。

### 4. 连接迁移（最有辨识度的特性）
TCP 连接由**四元组**（源IP,源端口,目标IP,目标端口）标识。手机从 Wi-Fi 切 4G，源 IP 变了 → 四元组变了 → 连接必须断开重建（TCP 层面没法"改 IP"）。

QUIC 的连接由**Connection ID**标识，CID 在握手中协商、可以轮换（每个包都能带新的 CID 序号），**和 IP/端口解耦**。换网络时，端点用同一个 CID + 新路径继续通信，只需做一次 **PATH_CHALLENGE/PATH_RESPONSE** 验证新路径可达（防地址伪造，也顺带解决 UDP 反射 DDoS 滥用的问题），**不用重新握手、不用重新拥塞控制慢启动**（cwnd 状态还在）。

**实际价值**：移动 App 弱网切换、地铁/电梯进出、笔记本合盖漫游——这些场景下 HTTP/2 要重建 TCP+TLS（几百 ms 到几 s），QUIC 无感。这也是为什么微信、抖音这类重移动场景的厂商对 QUIC/HTTP/3 投入最大。

### 5. 别只说优点——真实代价（说出来才像做过）
- **UDP 被运营商/企业网络歧视**：QoS 优先级低、被限速甚至直接丢；有些老旧防火墙根本不跟踪"UDP 会话"。上线 H3 必须**保留 H2 回退**（通过 DNS HTTPS/SVCB 记录或 Alt-Svc 协商），别裸上。
- **服务端 CPU/内存模型变了**：内核旁路意味着每个包都要用户态处理、加解密，单连接成本上升；LVS 之类基于四元组的 L4 负载均衡会**因为连接迁移破坏一致性**——必须做基于 CID 的哈希，且 CID 轮换时机要配合负载均衡。这是 H3 落地最实际的运维障碍。
- **可观测性退化**：Wireshark/TCP 抓包看不到明文，中间盒调试手段全部失效，必须依赖 **qlog**（导出每个包的时间/流/状态）来做事后分析。

一句话收尾：**QUIC 不是"更快的 TCP"，而是把传输层从内核搬到用户态后，重传粒度、拥塞算法和连接身份这三件事都能重新设计。**', 3, '答题提纲：
- 动机是内核里的 TCP 改不动，不是为了用 UDP
- H2 的队头阻塞在传输层：乱序数据不上交；QUIC 按 stream 独立排序才真正解掉
- 包号严格递增不复用 → RTT 估计无需 Karn 例外；ACK Range 原生 SACK
- 传输+加密握手合并：首连 1-RTT，重连 0-RTT（仅幂等请求可用，有重放风险）
- 连接用 Connection ID 标识，与四元组解耦 → 切网络不断连，PATH_CHALLENGE 验证新路径
- 代价：UDP 被限速/丢弃要留 H2 回退；L4 负载均衡要按 CID 哈希；抓包不可见要靠 qlog

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？', 1, NOW(), NOW(), 0),
(471, '证书链与证书固定', 'HTTPS 的证书是怎么被验证的？中间人攻击如何防？证书固定是什么？', '["HTTPS 与安全", "证书链", "CA", "证书固定"]', '### 信任链（不是"CA 签名所以可信"这么简单）
服务端在 TLS 握手中发送**证书链**：叶子证书 + 中间 CA 证书（通常不含根证书，根证书在客户端本地信任库里）。客户端逐段验证：

1. **签名验证**：用上一层证书的**公钥**验下一层证书的签名（叶子由中间 CA 签，中间 CA 由根签）。根证书是自签的，信任它是因为它在你 OS/浏览器的**信任库**里——**信任的锚点是人，不是密码学**。
2. **有效期**：notBefore/notAfter。注意 **中间 CA 的有效期必须覆盖叶子证书**，否则整链无效（真实事故：某 CA 中间证书到期导致全站证书报错）。
3. **密钥用法/扩展约束**：`basicConstraints CA:TRUE`、`keyUsage digitalSignature`、`extendedKeyUsage serverAuth`、`nameConstraints`。用错了就是"看起来合法但被判定无效"。
4. **域名匹配**：比对 SNI/URL 主机名与 SAN（现在只看 SAN，`CN` 早已被主流浏览器忽略）。支持 `*.example.com` 通配符，**但通配符只能占一个层级**：`*.a.example.com` 匹配 `x.a.example.com`，**不匹配** `x.y.a.example.com`。
5. **吊销检查**：
   - **CRL**：完整吊销列表，体积大、更新慢，现在基本只用于内网 PKI。
   - **OCSP**：在线查询单证书状态 → 有隐私问题（CA 知道谁在访问）和延迟。
   - **OCSP Stapling**：服务端自己定期取签好名的 OCSP 响应，握手里直接附上（省一个 RTT，也不泄露用户）。**这是生产必须开的**，并配 `Must-Staple`（TLS feature extension），否则客户端在拿不到 stapling 时会连不上。
   - **OCSP 必须设置超时兜底**：多家浏览器在 OCSP 无法访问时选择"继续连接"（soft-fail），这是刻意的可用性取舍。

### 中间人从哪来
- **合法 CA 签发错证书**（历史上有 CA 被入侵/内部误签）→ 客户端会完全信任。
- **企业网络装了根证书**：公司 IT 在客户端信任库放自签根，网关重签所有 HTTPS（DLP、审计）。**这不是攻击，但技术效果和 MITM 完全一致**——这也是"抓包工具能抓手机 HTTPS 流量"的原理（frida/Charles 需要用户在设备上装并信任 CA）。
- **DNS 劫持 + 自签证书**：普通用户会看到警告；但**很多 App 不校验证书**（用系统默认 TLS 但关了校验，或没做 pinning），直接中招。

### 证书固定（Certificate Pinning）
在客户端硬编码"只接受某个证书/公钥/CA"，绕过系统信任库：
- **叶子证书固定**：最严格，**续期就得发新版本 App**——几乎不能这么用。
- **公钥固定（SPKI Hash，RFC 7469 的 HPKP）**：指纹 = SHA256(SubjectPublicKeyInfo)。换证书只要不换密钥对就行，可接受。
- **备用固定（Backup Pin）**：固定**自家另一把私钥签的中间 CA 公钥**，防止主固定失效时 App 变砖。**必须配**，否则一次 CA 事故 = 全量用户不可用且无法热修。
- 现实约束：**Android 7+ / iOS 已弱化系统级 pinning 配置**，主流做法是用 **TrustKit / OkHttp CertificatePinner / network_security_config** 在 App 层实现，或者只在关键接口（支付、鉴权）pin，别全站 pin。

**HPKP 已被 RFC 7469 官方废弃**（2022 年），原因是 CA/网站误配置导致大面积不可访问。这个历史很重要，所以面试里说 pinning 一定要说"在客户端做 + 配备用固定 + 关键接口才做"，而不是"上 HPKP 头"。

### 实际工程清单（可直接落地）
- 服务端：`SSLStaplingResponderTimeout` 短、开 stapling、`ssl_session_tickets` 控制（会话票据影响前向保密——票据密钥长期保存 = 0-RTT/会话恢复的密钥一旦泄露可解密历史流量，应**定期轮换票据密钥**并把它当敏感资产管理）。
- 监控：证书**到期告警**（不要只靠续期脚本）、链完整性检查（少发中间证书是新手最常见错误，浏览器有时靠本地缓存的中间证书蒙混过关，但 curl/Java 客户端会直接失败）。
- **Java 客户端要单独提醒**：JDK 有自己独立的 `cacerts` 信任库，**不读操作系统信任库**（除非配 `javax.net.ssl.trustStore`）。系统里装了企业根证书，Java 应用照样报 PKIX path building failed——这是内网 Java 服务最经典的证书问题，解法是导入 cacerts 或用 `-Djavax.net.ssl.trustStore` 指自定义库。', 2, '答题提纲：
- 逐段验签 + 有效期（中间 CA 也要覆盖）+ EKU + SAN 域名匹配；通配符只占一层
- 信任锚是人：根证书在客户端信任库里
- 吊销走 OCSP Stapling（Must-Staple）；OCSP soft-fail 是刻意的可用性取舍
- 企业网关装了根证书做 MITM，和攻击在技术上同形
- pinning 用 SPKI 哈希 + Backup Pin，只在关键接口做；HPKP 已废弃
- Java 用自己的 cacerts 不读系统信任库 → PKIX 报错的头号原因

同主题高频追问：
- HTTPS 是怎么建立信任并加密的？TLS 1.2 和 1.3 有什么区别？
- HSTS 解决什么问题？XSS、CSRF、点击劫持分别怎么防？
- 对称加密和非对称加密的区别？实际怎么配合使用？', 1, NOW(), NOW(), 0),
(472, '四层七层与真实 IP', '四层负载均衡和七层有什么区别？真实客户端 IP 怎么透传？', '["负载均衡与网关", "负载均衡", "L4", "L7", "XFF"]', '### 分层差别（决定能力边界）
- **四层（L4）**：只看 IP+端口，按连接转发。典型：LVS（DR/NAT/FULLNAT 模式）、HAProxy TCP mode、云厂商 NLB、Envoy TCP proxy。
  - 优点：**几乎零解析成本**、协议无关（gRPC/WebSocket/私有协议都能走）、单机连接数高。
  - 缺点：**看不懂 HTTP**，无法按路径/域名路由、无法做灰度、无法终止 TLS（除非只做 TLS passthrough 且证书下发到后端）、拿不到 URL 就没法做 WAF。
- **七层（L7）**：解析 HTTP，按 Host/Path/Header/Cookie 路由。典型：Nginx、HAProxy http mode、Envoy、云 ALB、API 网关。
  - 优点：内容路由、A/B 与灰度、TLS 终止、限流熔断、改写 header、缓存。
  - 缺点：每个请求都要解析，CPU 成本高；**长连接/多路复用下反而复杂**（H2 一条连接上多路流，L7 代理要正确拆分）。

**一个高频追问**："四层是不是比七层快？"——**在短连接 HTTP/1.1 场景成立；在 HTTP/2 / gRPC 长连接场景，L7 的成本主要在解析而不是建连，差距远小于预期**。另外 LVS DR 模式下**响应包不经过 LB**（后端直接回客户端，只要求后端 VIP 配置 arp_ignore），所以"吞吐极高"其实是 DR 模式的特性，不能泛化成"四层天生更快"。

### DR / NAT / FULLNAT（讲清取舍才是重点）
- **DR（直接路由）**：LB 只改目的 MAC，后端保留源 IP（真实客户端 IP 天然可见），响应不经 LB → 吞吐最高。要求**同一二层**，且后端要抑制 ARP（`arp_ignore=1 arp_announce=2`），否则后端会把 VIP 的 ARP 应答抢过来。
- **NAT**：改目的 IP:Port，回程要再改回来，**响应也过 LB** → LB 成为瓶颈。
- **FULLNAT**：源和目的都改 → 真实客户端 IP 丢失，必须靠 **Proxy Protocol 或自定义 header** 带；好处是 LB 与后端可以跨网段、后端网关无需特殊配置，云内落地最省事。

### 真实客户端 IP 怎么透传（工程上必须答全）
1. **`X-Forwarded-For`**：追加式列表，`client, proxy1, proxy2`。风险：**客户端自己就能伪造**，所以必须**信任边界明确**：
   - 入口网关要**覆盖**（strip）外部传入的 XFF，不能 append 后直接给业务——否则日志/风控/限流全部可被伪造绕过，这是真实存在的安全漏洞。
   - 业务只信**自己那一段**：常见做法是只取"从右往左第一个不属于自家网段的地址"，或只信 `X-Forwarded-For` 的第 1 个（仅当入口做了 strip）。
2. **`X-Real-IP`**（Nginx 惯例）、`True-Client-IP`（Cloudflare 签名）、`CF-Connecting-IP`——同理需要验签或只在内网可信。
3. **Proxy Protocol（v1 文本 / v2 二进制）**：在 TCP 建连时由 LB 直接发出"真实源地址"，**应用层之前**，后端无法被伪造（因为是 LB 建立的连接），适合四层。HAProxy/Envoy/AWS NLB 都支持。注意：**后端必须开 `accept-proxy`/对应监听选项**，否则 Proxy Protocol 头会被当成请求内容解析（表现为"400 Bad Request: The plain HTTP request was sent to HTTPS port" 之类的怪错误）。
4. **TOA / 内核模块**（LVS FULLNAT 场景）：把真实 IP 塞进 TCP 选项，由内核模块还原，应用无感——**代价是必须改内核，云上通常用 eBPF 版**（阿里云 Toa/eBPF）。
5. **保留端口也要考虑**：风控常需要"IP+端口"做指纹，FULLNAT 会连源端口一起改。

### 会话保持（粘性）
- L7：`ip_hash` / `consistent_hash` / cookie 植入。
- 现代架构应该**尽量不做粘性**：把状态搬到 Redis/JWT，任何实例都能处理任何请求，扩容和滚动发布都不受影响。只有 WebSocket、大文件上传分片这类才真需要，**解法是"一致性哈希 + 有状态路由表"而不是简单 ip_hash**——扩容时 ip_hash 会打散已有连接。

### 还有一个必被追问的细节：健康检查与优雅摘流
L7 健康检查用 HTTP path，L4 用 TCP 连接探测。**要区分 liveness 和 readiness**：进程活着但线程池满了，L4 探测（能三次握手）会判定健康，实际全超时——所以后端过载时应该让健康检查接口返回非 200 主动摘流（这也是 `/health` 和 `/readiness` 分开的原因）。同时 LB 侧**摘除要有传播延迟**，所以应用关闭时要先"停止接收新请求 → 等待 LB 摘除 → 处理存量 → 退出"（graceful shutdown + preStop sleep），否则滚动发布必然出现 502。', 2, '答题提纲：
- L4 只看四元组：协议无关、开销小、看不懂 HTTP；L7 能内容路由/TLS 终止/WAF
- LVS DR 响应不经 LB 且保留源 IP，要求同二层并抑制 ARP；FULLNAT 跨网段但丢源 IP
- XFF 必须入口 strip 后重写，否则可被客户端伪造绕过风控
- Proxy Protocol 在 TCP 层带真实源，后端要显式开启否则解析成请求内容
- 会话保持应尽量改成无状态；真有长连接需求用一致性哈希而非 ip_hash
- 健康检查分 liveness/readiness；优雅摘流要等 LB 传播，否则发布必出 502', 1, NOW(), NOW(), 0),
(473, 'HTTP 连接池与 keep-alive', 'HTTP 连接池该怎么配？keep-alive 参数和连接复用有哪些坑？', '["HTTP", "连接池", "keep-alive", "超时"]', '这题在面试里的真实形态是："你们服务的 HTTP 客户端怎么配的？"——答不出来基本就被判定"没上过生产"。

### keep-alive 的两层含义
- HTTP/1.1 **默认开启**长连接（除非 `Connection: close`）。但"默认开"不等于"配置对"。
- 关键参数成对存在，**两端的超时值必须匹配**，否则一定出错：
  - `keepalive_timeout`（服务端空闲多久关）与 `keep-alive: timeout=N`（HTTP 头只是建议，客户端各家实现不遵守）；
  - **`max_keepalive_requests`**（一条连接处理多少个请求后关闭）——高 QPS 下不配这个，一条连接会活很久，导致**负载均衡无法重新分配**（新扩容的实例分不到流量，LB 后端连接数永远偏斜）。这是最常被忽略的一条。

### 三个必须知道的坑
**坑 1：服务端空闲关闭 vs 客户端复用的竞争（race）**
服务端在 timeout 到点时发 FIN，客户端恰好在同一毫秒复用这条连接发请求 → 客户端写入成功但连接已关，表现为 **`java.io.IOException: Connection reset` / `NoHttpResponseException`**（后者说明请求可能已经发出去、也可能没被处理）。
- 正解：**客户端空闲驱逐时间必须严格小于服务端 keepalive_timeout**（留一个缓冲，比如服务端 60s、客户端 45s；连接最大空闲时间 < 服务端）。这是所有成熟连接池（HikariCP、OkHttp、Apache HC、Netty）都提供 `idleTimeout/evictAfter` 的原因。
- 加重因素：**中间硬件 LB / 云 LB 也有空闲超时**（AWS NLB 350s、ALB 固定 60s、很多网络设备 300s），而且它不会通知你。**取链路上最短的那个**作为客户端空闲上限。
- 幂等：这类错误下请求可能已执行，重试必须靠**幂等键**，不是靠"GET 才重试"。

**坑 2：连接数不是越大越好**
- 每条连接在服务端 = 一个 fd + 内存缓冲。Tomcat（NIO）maxThreads、Nginx worker_connections、后端 fd 上限，**任何一环是短板**。
- **超过对端处理能力，多出来的连接只会让排队变长、延迟上升**（并发 ↑ 但吞吐有上限，Little''s law：并发 = 吞吐 × 延迟）。
- 真实故障模式：**客户端池 200 连接、服务端工作线程 200、但 Nginx upstream 只有 64** → 后端超时全在 Nginx 队列里。定位靠看每一层的活跃/等待连接数指标。
- **池要按下游拆分**，不要全局一个大池：慢下游会占满共享池，导致快接口也拿不到连接（**舱壁隔离 bulkhead**）。

**坑 3：DNS 不会在复用连接上重新解析**
连接一旦建立，后续请求走同一条 TCP，**不会再查 DNS**。所以：
- 想用 DNS 做负载均衡/切流，在长连接下**完全无效**——必须强制重建连接（连接 TTL / `max_keepalive_requests` 调小 / 客户端配 DNS 缓存时间）。
- 云上"换 IP 做故障切换"失败的经典原因就是客户端复用了到旧 IP 的连接。**运维话术**：切流后要等连接池老化，或主动 `closeIdleConnections()`。
- Java 尤其严重：**JVM 默认 `networkaddress.cache.ttl` 在装了 SecurityManager 时是 -1（永久缓存）**，不设 SecurityManager 默认 30s。生产要显式配 `-Dsun.net.inetaddr.ttl=10` 或改 `java.security`。

### 不同客户端的实际配置要点
- **OkHttp**：`ConnectionPool(maxIdle, keepAliveDuration)`（只限制**空闲**连接数，不限制活跃数——想限并发要另配 Interceptor + Semaphore 或用 `Dispatcher` 的 maxRequests/maxRequestsPerHost）。**`maxRequestsPerHost` 默认才 5**，是 OkHttp 高并发打不满的第一号原因。
- **Apache HttpClient**：`PoolingHttpClientConnectionManager` 的 `maxTotal`/`maxPerRoute`（默认只有 2/2，几乎必须调），配 `validateAfterInactivity`（间隔多久检查池里的空闲连接）。
- **Java 11 HttpClient**：**连接池不可配**（没有空闲驱逐参数），只能靠服务端关；这也是很多团队回到 OkHttp/HC 的原因。
- **Nginx 上游**：`upstream { keepalive 32; }`（每 worker 保留的空闲连接数）+ 必须 `proxy_http_version 1.1;` 和 `proxy_set_header Connection "";` 才能复用到后端——**这三行少一行就等于短连接**，是最高频的 Nginx 配置错误。
- **gRPC/HTTP2**：一条连接跑多路流，池化意义不同——应该**多连接做 L4 负载均衡**（每连接被 LB 独立分桶），这也是 gRPC 官方建议配多个子通道的原因。

### 怎么判断"是不是池不够"
看三个指标：**池等待时间（borrow 耗时）P99**、活跃连接数、拒绝/超时次数。等待时间长 + 活跃数打满 = 池不够；等待时间长 + 活跃数不满 = **连接被慢请求拖住或对端 hang**，扩池只会加剧下游压力。', 2, '答题提纲：
- 服务端 keepalive_timeout 必须 > 客户端空闲驱逐时间；差值就是防 race 的缓冲
- max_keepalive_requests 不配会导致 LB 流量偏斜、新实例分不到流量
- Connection reset / NoHttpResponseException 多由复用已关连接造成，重试需幂等键
- 连接数受每层最短板限制；池要按下游拆（舱壁隔离）
- 复用连接不再查 DNS：切流要重建连接；JVM 可能永久缓存 DNS
- Nginx 复用到后端必须同时配 keepalive + proxy_http_version 1.1 + 清空 Connection 头
- 判断池不足看 borrow 等待时间 + 活跃数，不要只调大 maxTotal

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？', 1, NOW(), NOW(), 0),
(474, 'chunked 与 Range 续传', 'Content-Length 和 chunked 传输有什么区别？断点续传怎么做？', '["HTTP", "chunked", "Content-Length", "Range"]', '### 二选一：告诉长度 vs 边说边报
- **Content-Length**：正文精确字节数。优点是接收方**能立即判断完整性**（收到长度就结束，不多不少），中间设备能据此算进度、限大小、判断截断。缺点是你必须**先知道大小**——要么读全量，要么先算。
- **Transfer-Encoding: chunked**（仅 HTTP/1.1，**HTTP/2 里没有 chunked 这个概念**，帧本身就是分块 + `END_STREAM` 标志）：不知道总长时用。每块 `[hex大小][CRLF][数据][CRLF]`，末尾一个 0 长度块 = 结束标志。
  - **流式输出的标准做法**：SSE、大文件动态生成、JSON 分页导出、LLM token 流式返回——**这些都是"不知道总长"的场景**，不配 chunked 就得先缓存全量（内存打爆或首字节延迟极高）。
  - 代价：① 接收方不知道总长 → 无法显示下载进度；② **中间设备无法验证完整性**，一旦连接被异常中断，只有靠 0 长度块缺失才能判定截断（而 chunked 本身没有校验，所以**关键传输要靠上层校验**）；③ 每个 chunk 有 5 字节左右开销，**逐 token 发 tiny chunk 会显著浪费带宽**——LLM 流式服务应该攒若干 token 再 flush（这也是各家网关做"批量转发"的原因）。

### 两个真实的坑
1. **Content-Length 与 chunked 同时出现**，或**重复 Content-Length 头值不同** → 这是 **请求走私（CL.TE / TE.CL / desync）** 的成因：前端代理和后端对同一份报文长度理解不同，多出来的字节会被当成下一个请求。**防御：入口层严格拒绝同时携带两者的请求，禁止未知 Transfer-Encoding**。这题被追问时能说出"请求走私"就是加分。
2. **HEAD 请求**：响应必须带与 GET 相同的 `Content-Length`（表示"如果 GET 会有多大"）但**没有 body**。用 Content-Length 判断 body 是否收全的实现，处理 HEAD 会一直等 → 经典客户端 bug。

### 断点续传（Range）
服务端要做的：
-  advertise：`Accept-Ranges: bytes`（告诉客户端支持）。
- 请求：`Range: bytes=0-1023`（闭区间）、`bytes=-500`（最后 500 字节）、`bytes=1024-`（到末尾）。多区间：`bytes=0-99,200-299`。
- 响应：
  - 满足 → **206 Partial Content** + `Content-Range: bytes 0-1023/12345`（总大小）；
  - 区间语法错 → **400**；
  - 区间超出文件（如 `bytes=99999999-`）→ **416 Range Not Satisfiable** + `Content-Range: bytes */12345`；
  - 不支持 Range → 直接 **200 返回全量**（客户端必须能容忍这个降级，不要按 206 解析 200 的响应）。
- 多区间 → `multipart/byteranges` 响应，**boundary 必须与 Content-Type 里一致**；因为要拼 multipart，响应就没有单一 Content-Length，靠 part 内部长度界定。

**必须注意的一致性**：Range 是"按字节偏移取"，前提是**文件内容没变**。所以：
- 文件被替换（大小/内容变了）时，老 offset 会取到错数据 → 用 **`ETag` 配合 `If-Range`**：`If-Range: "<etag>"`，匹配才返回 206，不匹配返回 **200 全量**（客户端从头下）。这是断点续传正确性的唯一保证，也是最多人漏掉的一条。
- 大文件下载/对象存储分片（S3/OSS 的 multipart）也是同一套 Range 语义，只是切分由服务端管理。
- 视频拖动播放、下载器多线程分块、`curl -C -`、`wget -c` 全部基于这套。

**边界**：Range 请求**必须和缓存/CDN 配合想清楚**——CDN 若把 206 当普通响应缓存，会缓存到一个片段当作整个资源（真实事故）。正确做法：`Vary: Range` 或让 CDN 对带 Range 的请求做分片缓存（现代 CDN 支持 byte-range caching），并且 206 响应要带 `Cache-Control` 明确可缓存性。', 1, '答题提纲：
- Content-Length 让接收方能校验完整性但要求先知大小；chunked 用于流式（SSE/LLM/动态导出）
- HTTP/2 没有 chunked 编码，帧机制替代
- tiny chunk 浪费带宽：流式要攒批 flush
- CL 与 chunked 同时出现 = 请求走私成因，入口层必须拒绝
- 断点续传：Accept-Ranges / Range / 206+Content-Range / 416 超界 / 不支持则 200 全量
- 必须用 ETag + If-Range 保证文件变更后不拼接错位
- CDN 缓存 206 要配 Vary 或分片缓存，否则会把片段当整资源

同主题高频追问：
- HTTP/1.1、HTTP/2、HTTP/3 分别解决什么问题？
- GET 和 POST 有什么区别？是不是 GET 一定安全、POST 一定不安全？
- HTTP 的强缓存和协商缓存是怎么工作的？
- 常见 HTTP 状态码有哪些？401/403、502/503/504 分别说明什么？', 1, NOW(), NOW(), 0),
(475, 'tcpdump 与 Wireshark 实操', '线上抓包排查网络问题，tcpdump / Wireshark 你怎么用？', '["网络层排障", "tcpdump", "抓包", "排障"]', '这题区分"看过博客"和"真的排过障"。核心不是记命令，而是**知道在抓包的哪个位置抓、以及怎么读**。

### 1. 在哪抓（决定结论有效性）
链路上有四个抓包点，**每个抓不到不同的东西**：
```
客户端容器 → 客户端宿主机 → (LB/网关) → 服务端宿主机 → 服务端 Pod → 应用进程
```
- **抓 Pod 内**（`tcpdump -i eth0`）：能证明"包进到了容器网络命名空间"，但看不到 CNI overlay 外层封装。
- **抓宿主机物理网卡**：看到 VXLAN/IPIP 封装后的外层包（源 IP 变成宿主机 IP），**这时你在过滤"客户端 Pod IP"是匹配不到的**——这是容器环境抓包最常见的"抓到了但看着不像"的困惑来源。
- **在 LB / 网关抓**：证明"我发出去了 / 对方收到了"，是判断责任边界（我方 vs 对端）的唯一依据。
- 排查原则：**两端同时抓**（客户端 + 服务端各一份 pcap），对比同一序号在哪里消失，就能定位丢包环节。

### 2. 命令要点（少踩坑）
```bash
# -nn 不解析端口/主机名（否则 DNS 反解会自己引入延迟和丢包！）；-w 写文件；别用 -A 直接刷终端
tcpdump -i any -nn -s 0 -w /tmp/cap.pcap ''tcp port 8080 and (tcp[tcpflags] & (tcp-syn|tcp-fin|tcp-rst) != 0)''
# 只抓问题流量，减少噪声与文件（大流量下 -s 0 会丢包，需要截断：-s 96）
tcpdump -i eth0 -nn -s 128 -w slow.pcap ''tcp port 3306 and greater 100''
```
- **必须 `-nn`**：默认 tcpdump 会做反向 DNS，在高流量下**它自己就成为丢包源**，还会引入解析延迟让你看到"假的时间间隔"。
- **`-s 0`（snaplen）在 10G 或高 PPS 下会丢包**：加 `-B 4096`（缓冲区）或截断为 `-s 96`（够看头部）。**抓包丢了会得出完全相反的结论**，一定要看 tcpdump 结束时报的 `packets dropped by kernel`。
- **`-i any` 在容器里能看到所有网卡**，但顺序可能与实际路径不一致。
- 大流量优先用 **`ss -i` / `nstat -az` / eBPF（`tcptraceroute`、`biotop`、`tcplife`）** 而不是全量抓包；pcap 只用于确认头部语义。
- 安全：pcap 含**明文密码、Cookie、请求体**。落盘后要限权限、用完删；**别把生产 pcap 直接贴到工单/群里**，这是真实的合规事故。

### 3. Wireshark 里最先看的四件事
1. **Statistics → TCP Stream Graph（Time/Sequence 或 Stepping Stone）**：一眼看吞吐曲线、重传点、窗口收缩，比自己数包快 10 倍。
2. **过滤语法**（背这几条就够用）：
   - `tcp.analysis.retransmission`（超时重传）、`tcp.analysis.fast_retransmission`
   - `tcp.analysis.out_of_order`（乱序）、`tcp.analysis.zero_window`（对端 0 窗口 → 应用读不过来）、`tcp.analysis.window_update`
   - `tcp.analysis.bytes_in_flight`（显示字段，看真实并发未确认量 = BDP）
   - `http.time > 0.5`、`tcp.stream eq 12`（单条连接，做时序分析必用）
3. **看三次握手确认 RTT**：SYN → SYN-ACK 的间隔 = **纯网络 RTT**；把它和"请求发出 → 首个响应字节"对比，就能分离出**网络耗时 vs 服务端处理耗时**。这是最有价值的一招：**如果 SYN-RTT 10ms 而响应 800ms，别再去查网络，去查服务端**。
4. **区分"谁先断"**：RST 是谁发的（看 IP 方向）——客户端主动取消/超时会 RST；中间设备（LB、防火墙会话表溢出）也会伪造 RST（特征：RST 的 seq 不合理、TTL 与正常包不同，说明"不是同一台机器发的"）。**TTL 不一致是判定"有中间设备插包"的可靠技巧**。

### 4. 几个典型判读结论（可直接用）
- **"客户端说服务端慢，服务端日志说很快"** → 抓包看 SYN→首个数据包之间有没有 40ms（Nagle+延迟 ACK）、看有没有重传、看 zero window（服务端接收缓冲区满，应用没读）。
- **"响应体收到一半就断"** → 找最后的 RST 方向；如果是服务端发的且之前有大 gap，常见于**应用序列化异常/OOM 被 kill**。
- **"偶发慢 3 秒"** → 几乎一定能在 pcap 里找到一次 RTO（200ms/400ms/800ms/1.6s 序列，累起来正好接近 3s）→ 然后问：为什么有重传？是链路丢包还是 ACK 丢失。
- **TLS 流量看不到内容** → 配 `SSLKEYLOGFILE` 导出会话密钥让 Wireshark 解密（浏览器/Java/OkHttp 都支持，但**生产不要用**，等于关掉加密）。
- 时间戳：pcap 两端时间不同步会导致"看起来 A 先 B 后"错乱，**必须开 NTP/PTP**，或用相对时间分析（只看同方向间隔）。', 2, '答题提纲：
- 两端同时抓才能定位丢包环节；容器里宿主机抓到的是 overlay 外层包，过滤条件要改
- 必加 -nn：默认反解 DNS 会让 tcpdump 自己丢包并伪造延迟
- 高 PPS 下 -s 0 会丢包，看 dropped by kernel 判断抓包是否可信
- SYN→SYN-ACK = 纯 RTT；与首字节响应对比可分离网络耗时与服务端耗时
- 关键过滤器：retransmission / fast_retransmission / zero_window / tcp.stream eq N
- RST 的 TTL 与正常包不一致 → 说明中间设备插包，不是端点发的
- 偶发 3s 慢多半是 RTO 指数退避累加；抓包能直接看到退避序列

同主题高频追问：
- 线上接口偶发超时，怎么从网络层面定位？
- ping 不通就等于服务不通吗？说说 ICMP 和 traceroute 的原理', 1, NOW(), NOW(), 0);

-- 5) 题库-题目关联
INSERT INTO `question_bank_question` (`questionBankId`, `questionId`, `userId`)
VALUES
(8, 441, 1),
(8, 442, 1),
(8, 443, 1),
(8, 444, 1),
(8, 445, 1),
(8, 446, 1),
(8, 447, 1),
(8, 448, 1),
(8, 449, 1),
(8, 450, 1),
(8, 451, 1),
(8, 452, 1),
(8, 453, 1),
(8, 454, 1),
(8, 455, 1),
(8, 456, 1),
(8, 457, 1),
(8, 458, 1),
(8, 459, 1),
(8, 460, 1),
(8, 461, 1),
(8, 462, 1),
(8, 463, 1),
(8, 464, 1),
(8, 465, 1),
(8, 466, 1),
(8, 467, 1),
(8, 468, 1),
(8, 469, 1),
(8, 470, 1),
(8, 471, 1),
(8, 472, 1),
(8, 473, 1),
(8, 474, 1),
(8, 475, 1);

-- 6) 校验
-- SELECT COUNT(*) cnt, SUM(answer LIKE '%```%') code, ROUND(AVG(CHAR_LENGTH(answer))) avg_len FROM `question` WHERE `id` BETWEEN 441 AND 475;
-- SELECT priority, COUNT(*) FROM `question` WHERE `id` BETWEEN 441 AND 475 GROUP BY priority;


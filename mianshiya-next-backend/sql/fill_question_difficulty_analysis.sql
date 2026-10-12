-- 补充题目难度(priority: 1简单/2中等/3困难)与答案解析
use mianshiya;
-- 客户端不指定字符集时会按系统 locale 猜（Windows 猜 gbk、容器里猜 latin1），猜错中文就二次编码
SET NAMES utf8mb4;

UPDATE question SET priority = 2, answerAnalysis = '变量提升（Hoisting）是 JS 引擎在编译阶段将 var 和 function 声明提升到函数作用域顶部的机制。注意：只有声明被提升，赋值不会；let/const 存在暂时性死区（TDZ），提升后未初始化前访问会报 ReferenceError。答题时建议区分 var / let / const 三者的行为差异。' WHERE id = 1;
UPDATE question SET priority = 1, answerAnalysis = 'Flexbox 是一维布局模型，核心是主轴与交叉轴。容器属性（display/flex-direction/justify-content/align-items/flex-wrap）与项目属性（flex-grow/flex-shrink/flex-basis）要分开记忆。经典应用：水平垂直居中、等分栏、圣杯布局。' WHERE id = 2;
UPDATE question SET priority = 1, answerAnalysis = '语义化指使用含义正确的标签（header/nav/main/article/section/footer）组织页面。价值在于：提升可读性与可维护性、有利于 SEO 抓取、帮助屏幕阅读器等无障碍访问。可结合"移除 CSS 后页面结构依然清晰"来理解。' WHERE id = 3;
UPDATE question SET priority = 2, answerAnalysis = 'React 状态管理分层次：组件内 useState/useReducer、跨组件 Context、全局可用 Redux/Zustand/MobX。回答时先说明"状态尽量就近放置"的原则，再按项目规模选择方案，并解释单向数据流的好处。' WHERE id = 4;
UPDATE question SET priority = 2, answerAnalysis = '二分查找要求序列有序，每次将搜索区间减半，时间复杂度 O(log n)。易错点：边界条件 left <= right、mid 溢出用 left + (right-left)/2、以及查找左/右边界时收缩方式的差异。可扩展到旋转数组等变体题目。' WHERE id = 5;
UPDATE question SET priority = 2, answerAnalysis = '索引本质是 B+ 树结构，将随机 IO 变为顺序 IO，大幅加速查询。代价是占用空间且降低写性能。要点：最左前缀原则、覆盖索引避免回表、区分聚簇索引与二级索引、以及索引失效场景（函数、隐式转换、前导模糊）。' WHERE id = 6;
UPDATE question SET priority = 1, answerAnalysis = 'HTTPS = HTTP + TLS。核心区别：①证书认证身份；②非对称协商密钥 + 对称加密传输；③完整性校验防篡改。默认端口 80 vs 443。可补充 TLS 握手流程和 HSTS 的作用。' WHERE id = 7;
UPDATE question SET priority = 2, answerAnalysis = '单例模式保证一个类仅有一个实例。JS 中常见实现：闭包 + 惰性加载、class 静态属性、Proxy。需能解释双重检查锁在多线程语言（Java）中的必要性，以及单例的优缺点（全局状态、难以测试）。' WHERE id = 8;
UPDATE question SET priority = 1, answerAnalysis = 'Git 分支是指向提交的 movable pointer。常用模型：Git Flow（main/develop/feature/release/hotfix）与 GitHub Flow。回答时结合 merge 与 rebase 的差异（历史记录、冲突处理、黄金法则：公共分支不要 rebase）。' WHERE id = 9;
UPDATE question SET priority = 1, answerAnalysis = '高频命令：docker build / run / ps / stop / rm / images / rmi / exec -it / logs / compose up。要点是区分镜像（只读模板）与容器（镜像的运行实例），以及 -d 后台运行、-p 端口映射、-v 数据卷的常用参数。' WHERE id = 10;
UPDATE question SET priority = 3, answerAnalysis = '性能优化体系：加载层（懒加载、代码分割、CDN、HTTP缓存、压缩）、渲染层（减少重排重绘、虚拟列表）、JS 层（防抖节流、Web Worker）。建议用 Performance 面板数据说话，遵循"先测量再优化"。' WHERE id = 11;
UPDATE question SET priority = 2, answerAnalysis = '闭包 = 函数 + 其词法作用域。典型应用：防抖节流、柯里化、模块化封装私有变量、React Hooks 底层。经典坑：循环中 var 与闭包配合（用 let 或 IIFE 解决）以及内存泄漏。' WHERE id = 12;
UPDATE question SET priority = 3, answerAnalysis = '事务 ACID：原子性（undo log）、一致性（目标）、隔离性（锁 + MVCC）、持久性（redo log）。重点讲清四种隔离级别及各自解决的脏读/不可重复读/幻读问题，MySQL 默认 REPEATABLE READ 通过间隙锁解决幻读。' WHERE id = 13;
UPDATE question SET priority = 1, answerAnalysis = 'BEM = Block__Element--Modifier，如 .card__title--active。好处：命名可预测、降低选择器权重冲突、团队协作规范统一。可对比 SMACSS、CSS Modules、Tailwind 等其他方案。' WHERE id = 14;
UPDATE question SET priority = 3, answerAnalysis = '每个对象有隐式原型 __proto__ 指向其构造函数的 prototype，形成原型链，属性查找沿链向上直到 Object.prototype 再到 null。需掌握 new 操作符四步、instanceof 原理，以及 Object.create / class extends 与原型链的关系。' WHERE id = 15;
UPDATE question SET priority = 2, answerAnalysis = 'React 16.8+ 生命周期：挂载（constructor → render → componentDidMount / useEffect）、更新（shouldComponentUpdate → render → getSnapshotBeforeUpdate → componentDidUpdate）、卸载（componentWillUnmount）。注意旧 API（componentWillMount 等）已被废弃，函数组件时代用 Hooks 管理副作用。' WHERE id = 16;
UPDATE question SET priority = 1, answerAnalysis = '404 是客户端错误：资源不存在；500 是服务端错误：代码异常。扩展对比 4xx 家族（400/401/403/405）与 5xx 家族（502/503/504）的语义差异，面试常结合 Nginx 日志排查场景提问。' WHERE id = 17;
UPDATE question SET priority = 1, answerAnalysis = '核心差异：类型系统（Java 静态强类型 vs Python 动态）、运行方式（JVM 字节码 vs 解释器）、性能、生态定位（企业级后端 vs 脚本/AI/数据）。相同点：都是面向对象、都有 GC。回答时避免拉踩，强调场景选型。' WHERE id = 18;
UPDATE question SET priority = 2, answerAnalysis = 'Vue2 用 Object.defineProperty 递归劫持数据，配合发布订阅（Dep/Watcher）；Vue3 改用 Proxy，解决新增属性/数组索引监听问题并支持惰性代理。编译层面还有静态标记（diff 优化）。' WHERE id = 19;
UPDATE question SET priority = 2, answerAnalysis = '前端工程化是用工程思维提效：模块化（ESM）、组件化、规范化（ESLint/Prettier/Commitlint）、自动化（构建打包 Vite/Webpack、CI/CD）、测试与监控。目标是降本增效、可持续维护，可结合团队实践举例。' WHERE id = 20;

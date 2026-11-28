-- =============================================================================
-- 题库补充：id=31「Python 自动化测试」 <- 文档题目分类入库
--
-- 覆盖章节：接口自动化(高优)、Web自动化(中等)、App自动化(低)
-- 题目：60 道，question id 固定占用 1561-1620
-- 说明：题面与分类取自技术文档目录；解析为按原文要点重写压缩后的笔记版（要点+关键结论+必要代码），未逐字搬运。
-- 幂等：可重复执行，只清理本区间数据，不动库里其他题目。
-- =============================================================================

SET NAMES utf8mb4;

-- 1) 清理本区间（仅本区间的链接与题目）
DELETE FROM `question_bank_question` WHERE `questionBankId` = 31 AND `questionId` BETWEEN 1561 AND 1620;
DELETE FROM `question` WHERE `id` BETWEEN 1561 AND 1620;

-- 2) 新建题库
INSERT INTO `question_bank` (`id`, `title`, `description`, `picture`, `userId`, `editTime`, `createTime`, `isDelete`)
VALUES (31, 'Python 自动化测试', 'Python 自动化测试面试题：接口自动化框架设计、pytest 与 unittest、requests/httpx 封装、数据驱动与用例分层、Web 自动化 Selenium/Playwright、报告与集成 CI。', '/assets/icon-python-test.png', 0, NOW(), NOW(), 0)
ON DUPLICATE KEY UPDATE `title` = VALUES(`title`), `description` = VALUES(`description`),
                        `picture` = VALUES(`picture`), `editTime` = NOW(), `isDelete` = 0;

-- 3) 题目
INSERT INTO `question` (`id`, `title`, `content`, `tags`, `answer`, `priority`, `answerAnalysis`, `userId`, `createTime`, `updateTime`, `isDelete`)
VALUES
(1561, '1. 你在项目中使用的接口自动化测试框架是什么？为什么选择它？', '你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？', '["接口自动化(高优)", "框架选型", "Requests", "Pytest", "Allure"]', '### 技术选型

项目中采用的是 **Requests + Pytest + Allure** 的组合方案，这是一套在接口测试领域非常成熟的技术栈。

### 选择理由

| 组件 | 核心优势 | 解决痛点 |
|------|---------|----------|
| Requests | 语法简洁，支持全部HTTP方法，自动管理Session | 降低HTTP请求编写门槛 |
| Pytest | fixture机制强大，参数化便捷，插件生态丰富 | 测试管理与CI集成 |
| Allure | 报告直观，支持用例分类与趋势分析 | 测试结果可视化展示 |

### 补充说明

- 该组合学习曲线平缓，团队新成员可快速上手
- 通过pytest-xdist可轻松扩展为并发执行
- 插件pytest-rerunfailures支持失败重试
- 整体方案既能满足功能验证，也便于后续扩展性能测试', 1, '答题提纲：
- 框架采用Requests+Pytest+Allure组合
- Requests负责HTTP请求，语法简洁易上手
- Pytest提供fixture和参数化能力，便于测试管理
- Allure生成可视化报告，支持趋势分析
- 方案扩展性强，支持并发和重试

同主题高频追问：
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？
- 你的框架是如何实现开发、测试、生产等多套环境的配置管理和快速切换的？', 1, NOW(), NOW(), 0),
(1562, '2. 请描述你设计的接口自动化测试框架的整体架构', '请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？', '["接口自动化(高优)", "分层架构", "框架设计"]', '### 五层架构设计

框架采用经典的分层模式，将不同关注点解耦，便于维护和扩展。

| 层级 | 职责 | 说明 |
|------|------|------|
| API层 | 封装接口请求 | 按业务模块划分，每个接口对应一个方法 |
| 用例层 | 编写测试逻辑 | 只关注业务流程，调用API层方法 |
| 工具层 | 通用能力封装 | 请求发送、日志记录、断言校验等 |
| 配置层 | 环境管理 | YAML管理多环境配置，支持快速切换 |
| 数据层 | 测试数据管理 | 支持YAML、JSON、Excel等多种格式 |

### 设计优势

- **职责单一**：每层只做一件事，修改接口不影响用例代码
- **易于扩展**：新增模块只需在对应层添加文件
- **数据驱动**：测试数据与逻辑分离，非技术人员也可维护数据
- **环境隔离**：配置独立管理，dev/test/prod一键切换', 1, '答题提纲：
- 框架分为API层、用例层、工具层、配置层、数据层
- API层按业务模块封装接口请求
- 用例层只关注业务逻辑，调用API层方法
- 配置层用YAML管理多环境，支持快速切换
- 分层设计实现职责单一和易于扩展

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？
- 你的框架是如何实现开发、测试、生产等多套环境的配置管理和快速切换的？', 1, NOW(), NOW(), 0),
(1563, '3. 如何实现接口请求的二次封装？', '在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？', '["接口自动化(高优)", "二次封装", "Requests", "日志", "异常处理"]', '### 封装思路

创建一个请求工具类，统一收口所有HTTP操作，在发送请求前后自动附加日志、异常处理等通用逻辑。

### 核心功能

```python
class RequestUtil:
    def __init__(self):
        self.session = requests.Session()

    def send_request(self, method, url, **kwargs):
        logging.info(f"请求URL: {method} {url}")
        logging.info(f"请求参数: {kwargs}")
        try:
            resp = self.session.request(method, url, **kwargs)
            logging.info(f"响应状态码: {resp.status_code}")
            return resp
        except requests.exceptions.Timeout:
            logging.error("请求超时")
            raise
        except requests.exceptions.ConnectionError:
            logging.error("连接异常")
            raise
```

### 封装要点

- **统一入口**：get/post/put/delete均走同一个方法
- **自动日志**：请求前后自动记录URL、参数、响应码
- **异常兜底**：捕获超时和连接异常，统一处理
- **Session复用**：自动管理Cookie，支持全局设置token', 1, '答题提纲：
- 创建RequestUtil工具类统一收口请求操作
- 统一请求入口，所有HTTP方法走同一方法
- 自动记录请求URL、参数和响应状态码
- 捕获超时和连接异常，统一异常处理
- 使用Session对象复用连接并管理Cookie

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？
- 你的框架是如何实现开发、测试、生产等多套环境的配置管理和快速切换的？', 1, NOW(), NOW(), 0),
(1564, '4. 如何设计API层实现接口的统一管理？', '你是如何设计API层来实现接口的统一管理和按模块组织的？', '["接口自动化(高优)", "API层", "模块化管理", "设计模式"]', '### 接口层组织策略

采用继承体系来管理：顶层定义通用的请求转发逻辑，各业务域各自维护一个接口类，方法名直接体现业务含义。

```python
class ApiBase:
    HOST = Config.get_base_url()

    def call(self, method, path, **kw):
        return RequestUtil().send_request(method, self.HOST + path, **kw)

class AccountApi(ApiBase):
    def do_login(self, name, pwd):
        return self.call(''POST'', ''/auth/signin'',
                         json={''name'': name, ''pwd'': pwd})

    def fetch_profile(self, uid):
        return self.call(''GET'', f''/users/{uid}/profile'')

class TradeApi(ApiBase):
    def place_order(self, uid, gid, num):
        return self.call(''POST'', ''/trade/order'',
                         json={''uid'': uid, ''gid'': gid, ''num'': num})
```

### 管理策略

| 策略 | 具体做法 | 收益 |
|------|---------|------|
| 按域拆文件 | 用户、交易、支付各一个文件 | 定位快、职责清 |
| 基类抽公共 | 域名拼接、日志等放父类 | 子类零重复 |
| 方法语义化 | do_login / fetch_profile | 调用一目了然 |
| 变更隔离 | 接口地址变了只改对应类 | 用例层零感知 |', 1, '答题提纲：
- 顶层基类封装域名拼接和请求转发
- 各业务域独立文件继承基类
- 方法名直接体现业务含义便于调用
- 接口变更只改对应类，用例无感知

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你的框架是如何实现开发、测试、生产等多套环境的配置管理和快速切换的？', 1, NOW(), NOW(), 0),
(1565, '5. 如何实现多环境配置管理？', '你的框架是如何实现开发、测试、生产等多套环境的配置管理和快速切换的？', '["接口自动化(高优)", "配置管理", "YAML", "多环境"]', '### 配置方案

使用YAML文件集中管理各环境配置，通过环境变量或配置项切换。

```yaml
# config.yaml
env: test

test:
  base_url: http://test-api.example.com
  db_host: test-db.example.com
  db_port: 3306

dev:
  base_url: http://dev-api.example.com
  db_host: dev-db.example.com
  db_port: 3306
```

### 读取逻辑

```python
class Config:
    @staticmethod
    def get_env():
        return os.environ.get(''TEST_ENV'', ''test'')

    @staticmethod
    def get_base_url():
        cfg = yaml.safe_load(open(''config.yaml''))
        env = Config.get_env()
        return cfg[env][''base_url'']
```

### 切换方式

- **方式一**：修改config.yaml中的env字段
- **方式二**：设置环境变量 `export TEST_ENV=dev`

### 设计要点

- 配置集中管理，避免硬编码
- 新增环境只需在YAML中添加节点
- 敏感信息（如密码）可通过环境变量注入', 1, '答题提纲：
- 使用YAML文件集中管理各环境配置
- 支持环境变量和配置文件两种切换方式
- Config类统一读取当前环境的配置项
- 新增环境只需添加YAML节点，无需改代码

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1566, '6. 如何实现测试数据的参数化？', '你的框架中是如何实现测试数据参数化和数据驱动测试的？', '["接口自动化(高优)", "参数化", "数据驱动", "Pytest"]', '### 两种数据驱动方式

**方式一：直接在用例上标注数据**

适合数据量较少的场景：

```python
@pytest.mark.parametrize("uname, pwd, code", [
    ("admin", "123456", 0),
    ("admin", "wrong", 1001),
    ("", "123456", 1002),
])
def test_login(self, uname, pwd, code):
    resp = self.user_api.login(uname, pwd)
    assert resp.json()[''code''] == code
```

**方式二：外部文件批量加载**

适合数据量大或需要频繁变更的场景：

```python
def load_yaml_data(path):
    with open(path) as fp:
        return yaml.safe_load(fp)[''items'']

@pytest.mark.parametrize("row", load_yaml_data("data/login.yml"))
def test_login_batch(self, row):
    r = self.user_api.login(row[''u''], row[''p''])
    assert r.json()[''code''] == row[''c'']
```

### 对比

| 维度 | 内联标注 | 外部文件 |
|------|---------|----------|
| 适用数据量 | 少量 | 大量 |
| 维护门槛 | 需懂代码 | 非技术可维护 |
| 改动范围 | 需改源码 | 只改数据文件 |', 1, '答题提纲：
- 内联标注适合少量测试数据场景
- 外部文件适合大量数据或频繁变更场景
- 通过parametrize装饰器驱动同一用例执行多组数据
- 数据与逻辑分离降低维护成本

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1567, '7. 如何实现统一的断言机制？', '框架中断言是如何统一封装的？提供了哪些类型的断言方法？', '["接口自动化(高优)", "断言", "工具类", "校验"]', '### 封装思路

创建断言工具类，将常用校验逻辑抽象为静态方法，失败时自动输出详细对比信息。

```python
class AssertUtil:
    @staticmethod
    def assert_status(response, expected):
        actual = response.status_code
        assert actual == expected, \\
            f"状态码不符: 期望{expected}, 实际{actual}"

    @staticmethod
    def assert_json_field(response, path, expected):
        actual = jsonpath(response.json(), path)[0]
        assert actual == expected, \\
            f"字段值不符: 期望{expected}, 实际{actual}"

    @staticmethod
    def assert_field_exists(response, path):
        result = jsonpath(response.json(), path)
        assert result is not None, f"字段{path}不存在"
```

### 断言类型

| 类型 | 说明 |
|------|------|
| 状态码断言 | 校验HTTP响应码 |
| 字段值断言 | 校验JSON中指定路径的值 |
| 字段存在性 | 校验响应中是否包含某字段 |
| 响应时间 | 校验接口耗时是否在阈值内 |

### 优势

- 断言格式统一，输出信息标准化
- 失败时自动打印期望值与实际值对比
- 可扩展失败截图、重试等增强功能', 2, '答题提纲：
- 创建AssertUtil工具类封装常用断言方法
- 提供状态码、字段值、存在性、响应时间四类断言
- 失败时自动输出期望值与实际值对比信息
- 统一断言格式便于扩展和维护

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1568, '8. Pytest的fixture在框架中如何应用？', '在你的接口自动化框架中，Pytest的fixture机制是如何被应用的？举几个典型场景。', '["接口自动化(高优)", "Pytest", "fixture", "依赖注入"]', '### 三大应用场景

**场景一：全局登录态管理**

```python
@pytest.fixture(scope="session")
def auth_token():
    resp = requests.post("http://api/login",
                         json={"user": "admin", "pwd": "123456"})
    return resp.json()["token"]
```

session级别fixture只登录一次，所有用例共享token。

**场景二：测试数据准备与清理**

```python
@pytest.fixture
def temp_user(user_api):
    uid = user_api.create_user(name="test")
    yield uid
    user_api.delete_user(uid)
```

通过yield实现前置创建、后置清理，保证环境干净。

**场景三：fixture链式依赖**

```python
@pytest.fixture
def auth_headers(auth_token):
    return {"Authorization": f"Bearer {auth_token}"}
```

### scope选择策略

| scope | 生命周期 | 典型用途 |
|-------|---------|---------|
| function | 每个用例 | 临时数据准备 |
| class | 每个类 | 类级别共享资源 |
| module | 每个模块 | 模块级初始化 |
| session | 整个会话 | 登录token、全局配置 |', 1, '答题提纲：
- session级fixture管理全局登录态
- yield实现数据前置创建与后置清理
- fixture支持链式依赖自动组装数据
- 通过scope灵活控制生命周期

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1569, '10. 如何处理接口的依赖关系？', '接口之间存在依赖关系（如先登录再下单），你的框架是如何处理这种依赖的？', '["接口自动化(高优)", "接口依赖", "token", "fixture"]', '### 依赖分类与处理

**第一类：Token依赖**

很多接口需要登录后携带token，通过conftest.py中的fixture统一管理：

```python
@pytest.fixture(scope="session")
def login_token():
    resp = requests.post(Config.get_base_url() + "/login",
                         json={"username": "admin", "password": "123"})
    return resp.json()["data"]["token"]
```

需要认证的用例直接引用该fixture即可。

**第二类：数据依赖**

如测试订单详情接口需要先创建订单：

```python
@pytest.fixture
def order_id(order_api):
    resp = order_api.create_order()
    oid = resp.json()[''data''][''id'']
    yield oid
    order_api.delete_order(oid)
```

### 复杂依赖处理

对于多步骤链式调用，在API层封装组合方法：

```python
def create_order_with_payment(self, user_id, amount):
    order = self.create_order(user_id, amount)
    self.pay_order(order[''id''])
    return order
```

### 要点

- 用yield保证数据用完后自动清理
- 组合接口方法减少用例层调用复杂度
- fixture的scope控制共享范围', 1, '答题提纲：
- Token依赖通过session级fixture统一管理
- 数据依赖通过yield fixture实现创建与清理
- 复杂场景封装组合接口方法简化调用
- 利用scope控制依赖数据的共享范围

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1570, '9. 如何在框架中实现日志管理？', '你的框架中日志管理是如何实现的？日志的格式和输出策略是怎样的？', '["接口自动化(高优)", "日志管理", "logging", "Allure"]', '### 日志工具类设计

基于Python标准库logging封装Logger类，实现分级输出和文件分割。

```python
class Logger:
    @staticmethod
    def get_logger(name):
        logger = logging.getLogger(name)
        logger.setLevel(logging.DEBUG)
        fmt = ''%(asctime)s [%(levelname)s] %(filename)s:%(lineno)d - %(message)s''
        formatter = logging.Formatter(fmt)

        # 控制台输出
        ch = logging.StreamHandler()
        ch.setLevel(logging.INFO)
        ch.setFormatter(formatter)

        # 文件输出，按日期分割
        fh = logging.handlers.TimedRotatingFileHandler(
            ''logs/test.log'', when=''D'', backupCount=7
        )
        fh.setLevel(logging.DEBUG)
        fh.setFormatter(formatter)

        logger.addHandler(ch)
        logger.addHandler(fh)
        return logger
```

### 核心策略

| 功能 | 实现方式 |
|------|---------|
| 分级输出 | DEBUG/INFO/WARNING/ERROR分设不同Handler |
| 双重输出 | 同时写控制台和文件 |
| 文件分割 | TimedRotatingFileHandler按天切分 |
| 报告集成 | 失败时将日志附加到Allure报告 |

### 价值

在CI环境中无法查看控制台时，日志文件是定位问题的关键依据。', 2, '答题提纲：
- 基于logging模块封装Logger工具类
- 支持控制台和文件双重输出
- 文件按日期自动分割保留历史
- 失败时日志附加到Allure报告中

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1571, '11. 如何实现接口测试报告？', '你的框架中接口测试报告是如何生成的？报告中包含哪些关键信息？', '["接口自动化(高优)", "测试报告", "Allure", "CI"]', '### 报告方案：Allure

通过Allure插件生成可视化HTML报告，流程如下：

### 实现步骤

**步骤一：安装集成插件**

```bash
pip install allure-pytest
```

**步骤二：用例中添加分类标注**

```python
@allure.feature("用户模块")
@allure.story("用户登录")
@allure.severity(allure.severity_level.BLOCKER)
def test_login(self):
    with allure.step("发送登录请求"):
        resp = self.user_api.login("admin", "123456")
    with allure.step("校验返回码"):
        assert resp.json()[''code''] == 0
```

**步骤三：附加附件信息**

```python
allure.attach(resp.text, "响应体", allure.attachment_type.TEXT)
```

**步骤四：执行并生成报告**

```bash
pytest --alluredir=./report_data
allure generate ./report_data -o ./report_html --clean
```

### 报告内容

- 用例通过率与失败详情
- 按功能模块分类统计
- 历史趋势对比
- 失败用例的请求和响应详情', 1, '答题提纲：
- 使用Allure生成可视化HTML测试报告
- 通过装饰器标注用例的模块、优先级和标签
- 关键步骤使用allure.step记录并附加附件
- 报告包含通过率、趋势、失败详情等信息

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1572, '12. 如何实现接口的数据库校验？', '接口调用后如何验证数据库中的数据是否正确写入？你的框架是如何实现数据库校验的？', '["接口自动化(高优)", "数据库校验", "SQL", "PyMySQL"]', '### 实现思路

封装数据库工具类，在接口调用后查询数据库验证数据一致性。

```python
class DBUtil:
    def __init__(self, config):
        self.conn = pymysql.connect(
            host=config[''db_host''],
            port=config[''db_port''],
            user=config[''db_user''],
            password=config[''db_pwd''],
            database=config[''db_name''],
            cursorclass=pymysql.cursors.DictCursor
        )

    def query_one(self, sql):
        with self.conn.cursor() as cursor:
            cursor.execute(sql)
            return cursor.fetchone()

    def close(self):
        self.conn.close()
```

### 使用示例

```python
def test_create_order(self):
    resp = self.order_api.create_order(user_id=1, amount=99.9)
    order_id = resp.json()[''data''][''order_id'']

    # 数据库校验
    row = self.db.query_one(
        f"SELECT status, amount FROM orders WHERE id={order_id}"
    )
    assert row[''status''] == ''created''
    assert float(row[''amount'']) == 99.9
```

### 注意事项

- 数据库连接信息从配置文件读取
- 测试结束及时关闭连接，避免泄露
- 不同环境对应不同数据库实例', 2, '答题提纲：
- 封装DBUtil工具类连接数据库
- 接口调用后查询数据库验证数据一致性
- 连接信息从配置文件读取，区分环境
- 测试结束及时关闭连接防止泄露

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1573, '13. 如何处理接口的加密和签名？', '当接口有加密或签名要求时，你的框架是如何处理这类安全机制的？', '["接口自动化(高优)", "加密", "签名", "MD5", "AES"]', '### 两类常见场景

**场景一：请求参数签名**

在基类中封装签名生成方法，发送请求前自动附加签名：

```python
import hashlib

def generate_sign(self, params, secret_key):
    sorted_str = ''&''.join(
        f"{k}={v}" for k, v in sorted(params.items())
    )
    raw = sorted_str + secret_key
    return hashlib.md5(raw.encode(''utf-8'')).hexdigest()
```

调用时自动计算并注入sign字段。

**场景二：响应体解密**

部分接口返回AES加密的数据，在请求工具类中统一处理：

```python
def decrypt_response(self, encrypted_text, key):
    cipher = AES.new(key.encode(), AES.MODE_ECB)
    decrypted = cipher.decrypt(base64.b64decode(encrypted_text))
    return json.loads(self._unpad(decrypted))
```

### 设计原则

| 原则 | 说明 |
|------|------|
| 独立封装 | 加解密逻辑独立为工具类 |
| 自动注入 | 签名在请求发送前自动计算 |
| 算法可换 | 修改加密算法不影响业务代码 |
| 密钥外置 | 密钥存放在配置中，不硬编码 |', 2, '答题提纲：
- 请求签名在基类中封装，发送前自动计算
- 响应解密在请求工具类中统一处理
- 加解密逻辑独立封装，算法变更不影响业务
- 密钥从配置文件读取，避免硬编码

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1574, '14. 如何实现接口的Mock测试？', '当依赖的第三方接口未就绪或不稳定时，你的框架是如何实现Mock测试的？', '["接口自动化(高优)", "Mock", "responses", "测试隔离"]', '### 两种Mock方式

**方式一：使用responses库拦截请求**

适合单元测试和集成测试中隔离外部依赖：

```python
import responses

@responses.activate
def test_query_user(self):
    responses.add(
        responses.GET,
        ''http://third-party.com/user/1'',
        json={''code'': 0, ''data'': {''name'': ''test''}},
        status=200
    )
    result = self.user_api.get_user_info(1)
    assert result.json()[''data''][''name''] == ''test''
```

**方式二：搭建独立Mock Server**

使用WireMock或mitmproxy搭建，支持更复杂的场景：

- 模拟延迟响应
- 返回各类错误码
- 按规则动态返回不同数据

### 适用场景

| 场景 | 推荐方式 |
|------|---------|
| 第三方接口未开发完成 | responses库 |
| 需要模拟超时/异常 | Mock Server |
| 开发阶段联调 | Mock Server |
| 单元测试隔离 | responses库 |

### 注意

Mock不能完全替代真实接口测试，上线前必须对接真实环境验证。', 2, '答题提纲：
- 使用responses库拦截HTTP请求返回预设数据
- 搭建Mock Server模拟延迟和异常场景
- Mock适合开发阶段和异常场景测试
- 上线前仍需对接真实接口验证

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1575, '15. 如何实现失败重试机制？', '对于网络波动导致的偶发失败，你的框架是如何实现失败重试机制的？', '["接口自动化(高优)", "失败重试", "pytest-rerunfailures", "稳定性"]', '### 实现方案

使用pytest-rerunfailures插件，支持全局和用例级别两种配置。

**全局配置（pytest.ini）：**

```ini
[pytest]
reruns = 2
reruns_delay = 1
```

所有失败用例自动重试2次，间隔1秒。

**用例级别配置：**

```python
@pytest.mark.flaky(reruns=3, reruns_delay=2)
def test_unstable_api(self):
    resp = self.order_api.query_order(100)
    assert resp.status_code == 200
```

### 使用原则

| 原则 | 说明 |
|------|------|
| 适度使用 | 仅针对网络波动等偶发场景 |
| 根因优先 | 接口本身有bug时重试无意义 |
| 日志记录 | 重试过程需记录日志便于排查 |
| 报告区分 | 标记重试通过的用例为不稳定 |

### 补充

重试机制是提升CI稳定性的辅助手段，核心还是要保证用例本身的健壮性。', 2, '答题提纲：
- 使用pytest-rerunfailures插件实现重试
- 支持全局配置和单条用例级别配置
- 重试仅适用于偶发性失败场景
- 接口本身有缺陷时应修复而非依赖重试

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1576, '16. 如何实现并发测试？', '你的框架是如何实现用例并发执行的？并发过程中需要注意哪些问题？', '["接口自动化(高优)", "并发测试", "pytest-xdist", "数据隔离"]', '### 并发执行方案

使用pytest-xdist插件，通过`-n`参数指定并发进程数：

```bash
pytest -n 4 --dist=loadfile
```

### 并发注意事项

**数据隔离**

每个用例使用独立的测试数据，避免并发时互相干扰：

```python
@pytest.fixture
def unique_user():
    uid = f"user_{uuid.uuid4().hex[:8]}"
    user_api.create_user(uid)
    yield uid
    user_api.delete_user(uid)
```

**共享资源加锁**

多个用例操作同一资源时，使用文件锁或分布式锁：

```python
import filelock

with filelock.FileLock("resource.lock"):
    # 操作共享资源
    pass
```

**scope调整**

session级fixture在并发时每个worker会各执行一次，需根据实际调整scope。

### 权衡

| 维度 | 并发 | 串行 |
|------|------|------|
| 执行速度 | 快 | 慢 |
| 数据复杂度 | 需隔离 | 简单 |
| 调试难度 | 较高 | 较低 |

并发能大幅提升效率，但增加了测试复杂度，需在速度和稳定性之间权衡。', 2, '答题提纲：
- 使用pytest-xdist插件通过-n参数并发执行
- 每个用例使用独立数据避免并发干扰
- 共享资源操作需加锁保护
- session级fixture在并发时行为需特别关注

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1577, '18. 如何实现接口性能测试？', '你的框架中是如何实现接口性能测试的？使用了什么工具，关注哪些指标？', '["接口自动化(高优)", "性能测试", "Locust", "TPS", "响应时间"]', '### 工具选型：Locust

可复用接口自动化中的API封装，编写性能脚本：

```python
from locust import HttpUser, task, between

class OrderUser(HttpUser):
    wait_time = between(1, 3)

    @task(3)
    def query_order(self):
        self.client.get("/api/orders/1")

    @task(1)
    def create_order(self):
        self.client.post("/api/orders",
                         json={"item": "book", "qty": 2})
```

执行命令：

```bash
locust -f locustfile.py --host=http://test-api.example.com
```

### 关注指标

| 指标 | 含义 | 参考阈值 |
|------|------|---------|
| TPS | 每秒事务数 | 根据业务需求定 |
| RT | 响应时间 | P99 < 500ms |
| 错误率 | 失败请求占比 | < 0.1% |
| 并发数 | 同时在线虚拟用户 | 按峰值设计 |

### 执行策略

- 功能测试通过后再进行性能测试
- 逐步加压找到系统瓶颈
- 关注响应时间拐点而非极限值', 2, '答题提纲：
- 使用Locust工具编写性能测试脚本
- 可复用接口自动化的API封装
- 重点关注TPS、响应时间和错误率
- 逐步加压发现系统性能瓶颈

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1578, '17. 如何实现持续集成CI/CD？', '你的接口自动化测试是如何集成到CI/CD流水线中的？整个流程是怎样的？', '["接口自动化(高优)", "CI/CD", "Jenkins", "自动化流水线"]', '### 集成方案：Jenkins流水线

### 完整流程

```yaml
# Jenkinsfile 示例
pipeline {
    stages {
        stage(''拉取代码'') {
            steps { git ''repo_url'' }
        }
        stage(''安装依赖'') {
            steps { sh ''pip install -r requirements.txt'' }
        }
        stage(''执行测试'') {
            steps {
                sh ''pytest testcases/ --alluredir=./report''
            }
        }
        stage(''生成报告'') {
            steps { sh ''allure generate ./report --clean'' }
        }
        stage(''结果通知'') {
            steps {
                sh ''python scripts/notify.py''
            }
        }
    }
}
```

### 触发方式

- **定时触发**：每日凌晨执行回归测试
- **代码提交触发**：PR合并后自动执行冒烟用例

### 通知机制

测试完成后通过企业微信机器人或邮件推送结果摘要：

```python
def send_notification(result):
    msg = f"总计{result[''total'']}条，通过{result[''pass'']}条，失败{result[''fail'']}条"
    wechat_bot.send(msg)
```

### 关键要求

- 测试环境必须稳定可靠
- 用例执行时间控制在合理范围
- 失败时能快速定位原因', 1, '答题提纲：
- 使用Jenkins搭建CI流水线
- 流程包含代码拉取、依赖安装、测试执行、报告生成、结果通知
- 支持定时触发和代码提交触发两种方式
- 通过企业微信或邮件推送测试结果

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1579, '19. 如何管理和维护测试用例？', '随着接口数量增长，你是如何管理和维护大量测试用例的？', '["接口自动化(高优)", "用例管理", "mark标记", "数据驱动"]', '### 三个管理维度

**维度一：标签分级**

使用Pytest的mark机制对用例分类：

```python
@pytest.mark.smoke
@pytest.mark.P0
def test_login(self):
    pass

@pytest.mark.regression
@pytest.mark.P1
def test_query_order(self):
    pass
```

执行时按需选择：`pytest -m smoke` 只跑冒烟用例。

**维度二：定期维护**

| 动作 | 频率 | 说明 |
|------|------|------|
| 接口变更同步 | 每次迭代 | 及时更新受影响的用例 |
| 过时用例清理 | 每月 | 删除已下线功能的用例 |
| 覆盖率统计 | 每迭代 | 确保新功能有对应用例 |

**维度三：数据驱动**

将测试数据与用例逻辑分离：

- 修改数据不影响代码
- 非技术人员也可维护数据文件
- 同一用例可批量执行多组数据

### 效果

通过分层分级和数据驱动，用例维护成本大幅降低，每次迭代只需关注增量变更。', 2, '答题提纲：
- 使用mark标记用例优先级和类型
- 按需执行冒烟、回归等不同范围用例
- 定期清理过时用例并统计覆盖率
- 数据驱动实现数据与逻辑分离

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1580, '20. 框架优化有哪些经验？', '在接口自动化框架的持续优化过程中，你积累了哪些经验和心得？', '["接口自动化(高优)", "框架优化", "性能", "可维护性"]', '### 五个优化方向

**方向一：执行性能**

- Session复用连接，减少TCP握手开销
- 启用pytest-xdist并发执行
- 缓存不变数据（如token），避免重复请求

**方向二：运行稳定性**

- 增加失败重试机制
- 优化等待策略，减少固定sleep
- 完善异常处理和兜底逻辑

**方向三：可维护性**

- 遵循单一职责原则
- 抽取公共方法消除重复代码
- 统一命名规范和注释风格

**方向四：可扩展性**

- 预留插件化扩展点
- 使用工厂模式创建不同环境配置

**方向五：监控告警**

- 集成CI后失败自动通知
- 记录成功率、响应时间等关键指标
- 形成趋势图发现退化

### 核心理念

框架优化是一个持续迭代的过程，需要根据团队反馈和实际问题不断改进，没有一步到位的完美方案。', 2, '答题提纲：
- 执行性能：Session复用、并发执行、缓存数据
- 运行稳定性：重试机制、优化等待、异常兜底
- 可维护性：单一职责、消除重复、规范命名
- 可扩展性：插件化扩展、工厂模式
- 监控告警：失败通知、指标趋势

同主题高频追问：
- 你在项目中使用的是什么接口自动化测试框架？当初选型时为什么选择了这套方案？
- 请介绍一下你设计的接口自动化测试框架采用了怎样的分层架构？各层的职责分别是什么？
- 在框架中你是如何对Requests库进行二次封装的？封装了哪些核心功能？
- 你是如何设计API层来实现接口的统一管理和按模块组织的？', 1, NOW(), NOW(), 0),
(1581, '1. 你在项目中使用的Web自动化测试框架是什么？为什么选择它？', '你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？', '["Web自动化(中等)", "框架选型", "Selenium", "POM", "Pytest"]', '### 技术选型

项目采用 **Selenium + Pytest + POM（Page Object Model）** 的组合方案。

### 选型理由

| 维度 | 选择 | 原因 |
|------|------|------|
| 浏览器驱动 | Selenium | 支持多浏览器，生态成熟，社区资源丰富 |
| 测试框架 | Pytest | fixture强大，参数化便捷，插件丰富 |
| 设计模式 | POM | 页面与用例解耦，维护成本低 |

### POM模式的价值

- 页面元素定位和操作封装在Page类中
- 测试用例只调用Page方法，不关心定位细节
- 页面改版时只需修改PO类，用例不受影响

### 补充工具

对于复杂场景也会结合Playwright，它执行速度更快，自动等待机制更智能，截图和录屏功能更强大。', 1, '答题提纲：
- 采用Selenium+Pytest+POM组合方案
- Selenium支持多浏览器，生态成熟
- POM模式实现页面与用例解耦
- 复杂场景可结合Playwright提升效率

同主题高频追问：
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？
- 在Web自动化中遇到元素定位不到时，你的排查思路和解决方案是什么？', 1, NOW(), NOW(), 0),
(1582, '2. 请描述你设计的Web自动化测试框架的整体架构', '请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。', '["Web自动化(中等)", "分层架构", "框架设计", "POM"]', '### 五层架构

```
project/
├── pages/        # 页面对象层
├── testcases/    # 测试用例层
├── base/         # 基础封装层
├── config/       # 配置管理层
├── data/         # 测试数据层
└── reports/      # 测试报告
```

| 层级 | 职责 | 内容 |
|------|------|------|
| Page层 | 封装页面操作 | 每个页面一个PO类，包含元素定位和业务方法 |
| TestCase层 | 编写测试逻辑 | 调用Page方法，只关注业务流程 |
| Base层 | 公共能力 | 浏览器初始化、等待、截图、滚动等 |
| Config层 | 参数管理 | 环境地址、浏览器类型、超时时间 |
| Data层 | 数据管理 | YAML/Excel格式的测试数据 |

### 设计优势

- 各层职责清晰，修改页面不影响用例
- 新增页面只需创建对应PO类
- 配置和数据外置，便于维护和切换', 1, '答题提纲：
- 框架分为Page、TestCase、Base、Config、Data五层
- Page层封装页面元素定位和操作方法
- TestCase层只关注业务流程调用Page方法
- Base层封装浏览器初始化和公共操作方法

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？
- 在Web自动化中遇到元素定位不到时，你的排查思路和解决方案是什么？', 1, NOW(), NOW(), 0),
(1583, '3. 什么是POM模式？如何实现？', '请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？', '["Web自动化(中等)", "POM", "设计模式", "页面对象"]', '### 核心理念

POM的精髓在于**页面与用例分离**：把元素定位和业务操作集中到Page类中，用例层只负责流程编排，不碰任何定位器。

### 代码落地

```python
class SignInPage:
    # 定位器集中声明
    _uid = (By.ID, "uid")
    _pwd = (By.ID, "pwd")
    _btn = (By.CSS_SELECTOR, ".submit")

    def __init__(self, drv):
        self.drv = drv

    def fill_uid(self, val):
        self.drv.find_element(*self._uid).send_keys(val)

    def fill_pwd(self, val):
        self.drv.find_element(*self._pwd).send_keys(val)

    def submit(self):
        self.drv.find_element(*self._btn).click()

    def do_sign_in(self, uid, pwd):
        self.fill_uid(uid)
        self.fill_pwd(pwd)
        self.submit()
```

用例侧调用：

```python
def test_sign_in(self):
    SignInPage(self.driver).do_sign_in("admin", "abc123")
    assert "Dashboard" in self.driver.title
```

### 三大好处

- 页面改版只动Page类，用例零改动
- 同一操作被多处复用，方法只写一遍
- 用例读起来像业务描述，可读性高', 1, '答题提纲：
- POM核心是页面与用例彻底分离
- 定位器集中在Page类中声明
- 用例只调用Page方法不碰定位器
- 页面改版只动Page类用例零改动

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？
- 在Web自动化中遇到元素定位不到时，你的排查思路和解决方案是什么？', 1, NOW(), NOW(), 0),
(1584, '4. Selenium中有哪些元素定位方式？你常用哪些？', 'Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', '["Web自动化(中等)", "元素定位", "XPath", "CSS", "Selenium"]', '### 八种定位方式

| 方式 | 说明 | 优先级 |
|------|------|--------|
| ID | 唯一标识，性能最佳 | 最高 |
| CSS Selector | 语法简洁，速度快 | 高 |
| XPath | 功能强大，支持文本和属性 | 中 |
| Name | 表单元素常用 | 中 |
| Class Name | 按类名定位 | 中 |
| Tag Name | 按标签名，匹配多个 | 低 |
| Link Text | 精确链接文本 | 低 |
| Partial Link Text | 模糊链接文本 | 低 |

### 常用示例

```python
# ID定位（首选）
driver.find_element(By.ID, "username")

# CSS定位（次选）
driver.find_element(By.CSS_SELECTOR, ".login-btn")
driver.find_element(By.CSS_SELECTOR, "[name=''email'']")

# XPath定位（复杂场景）
driver.find_element(By.XPATH, "//input[@placeholder=''请输入'']")
driver.find_element(By.XPATH, "//button[text()=''提交'']")
```

### 选择策略

优先用ID，其次CSS，复杂场景用XPath。尽量避免tag_name和link_text，定位不够精确容易出错。', 1, '答题提纲：
- Selenium提供8种定位方式包括ID、CSS、XPath等
- 优先使用ID定位，唯一且性能最佳
- CSS选择器语法简洁速度快作为次选
- XPath功能强大适合复杂定位场景

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- 在Web自动化中遇到元素定位不到时，你的排查思路和解决方案是什么？', 1, NOW(), NOW(), 0),
(1585, '5. 如何处理页面元素定位不到的问题？', '在Web自动化中遇到元素定位不到时，你的排查思路和解决方案是什么？', '["Web自动化(中等)", "元素定位", "等待机制", "iframe", "异常排查"]', '### 排查四步法

**第一步：确认元素是否在DOM中**

按F12打开开发者工具，搜索目标元素，确认它确实存在于页面源码中。

**第二步：检查是否在iframe内**

如果元素在嵌套的iframe里，必须先切过去：

```python
driver.switch_to.frame("myFrame")
el = driver.find_element(By.CSS_SELECTOR, ".target")
# 操作完毕后切回
driver.switch_to.default_content()
```

**第三步：判断是否加载延迟**

用显式等待直到满足条件：

```python
el = WebDriverWait(driver, 15).until(
    EC.presence_of_element_located((By.CSS_SELECTOR, ".target"))
)
```

**第四步：核对定位表达式**

在Console中用 `$x(''//div[@id="x"]'')` 或 `document.querySelector(''.cls'')` 验证。

### 工程化兜底

在BasePage中封装统一查找方法，自动处理等待和异常，减少逐条排查的成本。

### 常见坑位

| 场景 | 原因 | 解法 |
|------|------|------|
| Shadow DOM | 元素在影子根内 | 用JS获取shadowRoot |
| 动态ID | 每次刷新ID变化 | 改用稳定属性 |
| 新窗口 | 句柄未切换 | switch_to.window |', 1, '答题提纲：
- F12确认元素是否存在于DOM中
- 检查是否在iframe内并切换上下文
- 使用显式等待处理加载延迟
- 在Console中验证定位表达式准确性

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1586, '6. Selenium中的等待机制有哪些？如何选择？', 'Selenium中有哪几种等待机制？在实际项目中你是如何选择和搭配的？', '["Web自动化(中等)", "等待机制", "显式等待", "隐式等待", "Selenium"]', '### 三种等待机制

| 类型 | 说明 | 推荐度 |
|------|------|--------|
| 强制等待 sleep | 固定等待N秒 | 不推荐 |
| 隐式等待 implicitly_wait | 全局设置，查找元素时等待 | 兜底使用 |
| 显式等待 WebDriverWait | 针对特定条件等待 | 强烈推荐 |

### 代码示例

```python
# 隐式等待（全局兜底）
driver.implicitly_wait(5)

# 显式等待（关键元素）
WebDriverWait(driver, 10).until(
    EC.element_to_be_clickable((By.ID, "submit"))
)

# 强制等待（仅限特殊场景）
time.sleep(2)  # 如验证码倒计时
```

### 选择策略

- **项目初期**：设置较小的隐式等待（5秒）作为全局兜底
- **关键元素**：使用显式等待，设置明确的等待条件（可见、可点击、文本包含等）
- **避免sleep**：除非遇到验证码倒计时等必须固定等待的场景

### 显式等待常用条件

- `visibility_of_element_located` 元素可见
- `element_to_be_clickable` 元素可点击
- `text_to_be_present_in_element` 文本包含指定内容', 1, '答题提纲：
- Selenium提供强制等待、隐式等待和显式等待三种机制
- 显式等待针对特定条件，是推荐的首选方案
- 隐式等待设置较小值作为全局兜底
- 避免使用sleep除非遇到必须固定等待的场景

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1587, '7. 如何封装BasePage基类？', '你是如何设计BasePage基类的？它向子类暴露了哪些通用能力？', '["Web自动化(中等)", "BasePage", "封装", "公共方法"]', '### 设计目标

把每个页面都会用到的操作抽到基类，子类继承后开箱即用，杜绝重复代码。

### 核心实现

```python
class BasePage:
    _TIMEOUT = 10

    def __init__(self, drv):
        self.drv = drv
        self._wait = WebDriverWait(drv, self._TIMEOUT)

    def locate(self, locator):
        """等待并返回单个元素"""
        return self._wait.until(
            EC.visibility_of_element_located(locator)
        )

    def tap(self, locator):
        self.locate(locator).click()

    def write(self, locator, text):
        el = self.locate(locator)
        el.clear()
        el.send_keys(text)

    def read_text(self, locator):
        return self.locate(locator).text

    def snap(self, path):
        self.drv.save_screenshot(path)

    def enter_frame(self, locator):
        self.drv.switch_to.frame(self.locate(locator))

    def back_to_main(self):
        self.drv.switch_to.default_content()

    def scroll_into_view(self, locator):
        el = self.locate(locator)
        self.drv.execute_script(
            "arguments[0].scrollIntoView({block:''center''});", el
        )
```

### 方法清单

| 方法 | 用途 |
|------|------|
| locate | 自动等待后返回元素 |
| tap / write | 点击与输入 |
| read_text | 获取文本 |
| snap | 截图 |
| enter_frame / back_to_main | iframe进出 |
| scroll_into_view | 滚动到可视区 |

子类只需声明定位器并调用这些方法，无需关心等待和异常。', 1, '答题提纲：
- BasePage抽取所有页面共用的操作到基类
- locate方法内置显式等待自动处理异常
- 提供点击、输入、截图、iframe切换等通用方法
- 子类只需声明定位器即可调用

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1588, '8. 如何处理浏览器驱动的管理？', '在你的框架中，浏览器驱动的版本匹配和生命周期是如何管理的？', '["Web自动化(中等)", "浏览器驱动", "webdriver-manager", "fixture"]', '### 痛点

浏览器升级后驱动版本不匹配是常见问题，手动下载管理成本很高。

### 解决方案

引入webdriver-manager库，启动时自动检测浏览器版本并拉取匹配的驱动二进制：

```python
from selenium import webdriver
from selenium.webdriver.chrome.service import Service
from webdriver_manager.chrome import ChromeDriverManager

def make_chrome():
    svc = Service(ChromeDriverManager().install())
    return webdriver.Chrome(service=svc)
```

### fixture统一调度

```python
@pytest.fixture(scope="function")
def browser(request):
    name = request.config.getoption("--browser", default="chrome")
    if name == "firefox":
        drv = webdriver.Firefox()
    else:
        drv = make_chrome()
    drv.maximize_window()
    yield drv
    drv.quit()
```

### 关键设计

| 设计点 | 说明 |
|--------|------|
| 自动下载 | 无需手动放驱动到PATH |
| 用例隔离 | 每条用例拿新实例，状态不串 |
| 多浏览器 | 命令行 --browser=firefox 即可切换 |
| 资源回收 | yield后quit确保无残留进程 |
| 无头模式 | 加options即可支持headless运行 |', 2, '答题提纲：
- webdriver-manager自动匹配浏览器驱动版本
- conftest.py中fixture控制driver生命周期
- function级别scope保证用例间实例隔离
- 支持通过参数切换不同浏览器类型

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1589, '9. 如何处理弹窗（alert、confirm、prompt）？', 'Selenium中如何处理JavaScript弹出的alert、confirm和prompt对话框？', '["Web自动化(中等)", "弹窗处理", "alert", "Selenium"]', '### 操作步骤

Selenium通过切换到alert对象来完成对话框操作。

```python
# 等弹窗出现
alert = WebDriverWait(driver, 10).until(EC.alert_is_present())

# 读文本
msg = alert.text

# 点确认
alert.accept()

# 点取消
alert.dismiss()

# prompt可输入
alert.send_keys("hello")
alert.accept()
```

### 封装为通用方法

```python
def handle_dialog(self, act="accept", txt=None):
    """
    act: ''accept'' 确认 / ''dismiss'' 取消
    txt: prompt 类型要填入的文字
    """
    dlg = self._wait.until(EC.alert_is_present())
    content = dlg.text
    if txt:
        dlg.send_keys(txt)
    if act == "accept":
        dlg.accept()
    else:
        dlg.dismiss()
    return content
```

### 注意事项

- 必须先等弹窗出现，否则抛NoAlertPresentException
- alert和confirm只能确认或取消，不能输入
- prompt额外支持send_keys填入文字
- 封装到BasePage中各页面直接调用', 2, '答题提纲：
- 通过WebDriverWait等待弹窗出现
- 支持accept确认、dismiss取消和send_keys输入
- 必须等待弹窗出现后再操作
- 封装到BasePage中各页面复用

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1590, '10. 如何处理文件上传和下载？', 'Web自动化中文件上传和下载分别是怎么处理的？有哪些注意事项？', '["Web自动化(中等)", "文件上传", "文件下载", "Selenium"]', '### 文件上传

**input型上传**：直接传入文件路径即可

```python
f_el = driver.find_element(By.CSS_SELECTOR, "input[type=''file'']")
f_el.send_keys(r"C:\\files\\demo.txt")
```

**非input型上传**：需要pywinauto等库操作系统的文件选择窗口。

### 文件下载

通过Chrome选项预设下载路径并关闭弹窗提示：

```python
opts = Options()
opts.add_experimental_option("prefs", {
    "download.default_directory": r"C:\\downloads",
    "download.prompt_for_download": False,
})
drv = webdriver.Chrome(options=opts)
```

### 下载完成检测

```python
def await_download(folder, secs=30):
    """轮询直到下载完成"""
    for _ in range(secs):
        names = os.listdir(folder)
        done = [n for n in names if not n.endswith(''.crdownload'')]
        if done:
            return True
        time.sleep(1)
    return False
```

### 对比总结

| 操作 | 核心手段 | 注意 |
|------|---------|------|
| 上传 | send_keys传路径 | 非input需系统级工具 |
| 下载 | Chrome选项配置 | 轮询检测下载是否完成 |', 2, '答题提纲：
- input型上传直接send_keys传文件路径
- 非input上传需借助系统窗口模拟工具
- 下载通过Chrome选项预设路径关闭弹窗
- 轮询检测下载目录判断是否完成

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1591, '11. 如何处理动态元素（元素属性动态变化）？', '当页面元素的id或class是动态生成时，你是如何稳定定位这类元素的？', '["Web自动化(中等)", "动态元素", "XPath", "CSS", "轴定位"]', '### 两类动态场景

**场景一：属性值随机变化**

元素的id或class每次刷新都不同，用部分匹配策略：

```python
# CSS属性选择器 - 模糊匹配
drv.find_element(By.CSS_SELECTOR, "[id^=''node_'']")   # 以node_开头
drv.find_element(By.CSS_SELECTOR, "[class$=''-active'']") # 以-active结尾
drv.find_element(By.CSS_SELECTOR, "[data-role*=''tab'']") # 包含tab

# XPath contains函数
drv.find_element(By.XPATH, "//div[contains(@class, ''panel'')]")
```

**场景二：位置或内容动态变化**

借助稳定的父级或兄弟节点做锚点，用轴定位：

```python
# 通过稳定的父容器定位
drv.find_element(By.XPATH,
    "//section[@id=''main'']//button[text()=''提交'']")

# 通过兄弟节点轴定位
drv.find_element(By.XPATH,
    "//label[text()=''手机号'']/following-sibling::input")
```

### 核心原则

| 原则 | 说明 |
|------|------|
| 找稳定锚点 | 用不变属性做基准 |
| 优先CSS | 性能和可读性优于XPath |
| 避免绝对路径 | `/div[1]/div[3]` 极不稳定 |
| 自定义属性 | 建议开发加data-testid |', 2, '答题提纲：
- 属性动态变化用CSS模糊匹配或部分匹配
- 位置变化用轴定位借助稳定父级节点
- 避免使用绝对路径和动态索引
- 建议开发添加data-testid等稳定属性

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1592, '12. 如何处理表格数据的验证？', 'Web页面中的表格数据你是如何提取和验证的？', '["Web自动化(中等)", "表格验证", "XPath", "数据提取"]', '### 提取思路

通过遍历表格的行和列，将数据收集为二维列表后做断言。

```python
def extract_table(drv, table_locator):
    """提取表格全部数据（跳过表头）"""
    table = drv.find_element(*table_locator)
    rows = table.find_elements(By.TAG_NAME, "tr")
    result = []
    for row in rows[1:]:
        cells = row.find_elements(By.TAG_NAME, "td")
        result.append([c.text for c in cells])
    return result
```

### 常见断言场景

```python
# 校验某行某列的值
cell = drv.find_element(
    By.XPATH, "//table//tbody/tr[2]/td[3]")
assert cell.text == "已完成"

# 校验表格中是否包含特定文本
hits = drv.find_elements(
    By.XPATH, f"//table//td[contains(text(),''订单号'')]")
assert len(hits) > 0

# 校验总行数
data = extract_table(drv, (By.ID, "orderTable"))
assert len(data) == 10
```

### 工程化建议

将表格提取逻辑封装到PO类中，用例层只做断言，不关心DOM遍历细节。对于分页表格，需翻页后合并数据再校验。', 2, '答题提纲：
- 遍历tr和td提取表格数据为二维列表
- 支持按行列索引和按文本内容两种断言方式
- 表格提取逻辑封装到PO类中
- 分页表格需翻页合并后再校验

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1593, '13. 如何实现数据驱动测试？', '在Web自动化中你是如何实现数据驱动测试的？数据和用例是如何分离的？', '["Web自动化(中等)", "数据驱动", "parametrize", "YAML", "Pytest"]', '### 实现方案

将测试数据存放在YAML文件中，用例通过加载函数读取后传给parametrize。

**数据文件 data/signin.yml：**

```yaml
cases:
  - uid: "admin"
    pwd: "abc123"
    tip: "欢迎回来"
  - uid: "admin"
    pwd: "badpwd"
    tip: "密码不正确"
  - uid: ""
    pwd: "abc123"
    tip: "请输入账号"
```

**用例侧：**

```python
def load_cases(path):
    with open(path) as fp:
        return yaml.safe_load(fp)[''cases'']

@pytest.mark.parametrize("row", load_cases("data/signin.yml"))
def test_sign_in(driver, row):
    page = SignInPage(driver)
    page.do_sign_in(row[''uid''], row[''pwd''])
    assert row[''tip''] in page.get_tip_text()
```

### 优势

| 维度 | 效果 |
|------|------|
| 数据维护 | 非技术人员也能编辑YAML |
| 用例扩展 | 新增数据无需改代码 |
| 复用性 | 同一套逻辑跑多组数据 |
| 可读性 | YAML格式直观易懂 |', 2, '答题提纲：
- 测试数据存放在YAML文件中
- 用例通过parametrize加载外部数据
- 新增数据无需修改代码逻辑
- 非技术人员也能维护测试数据

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1594, '14. 如何处理滑动验证码？', '遇到滑动验证码时你是如何在自动化中处理的？', '["Web自动化(中等)", "验证码", "ActionChains", "模拟滑动"]', '### 处理策略

**策略一：ActionChains模拟滑动**

```python
from selenium.webdriver import ActionChains

def do_slide(driver, slider, distance):
    """一次性滑到目标位置"""
    ActionChains(driver).click_and_hold(slider)\\
        .move_by_offset(distance, 0).release().perform()
```

为提高通过率，可分段模拟人工轨迹：

```python
def human_slide(driver, slider, distance):
    action = ActionChains(driver)
    action.click_and_hold(slider)
    moved = 0
    while moved < distance:
        step = random.randint(8, 18)
        y_drift = random.randint(-3, 3)
        action.move_by_offset(step, y_drift)
        moved += step
        time.sleep(random.uniform(0.01, 0.06))
    action.release().perform()
```

**策略二：测试环境绕过**

让开发提供万能验证码或关闭验证码校验，这是最稳妥的方案。

**策略三：图像识别计算距离**

通过OpenCV对比缺口图与背景图，算出滑动偏移量。

### 建议

| 环境 | 推荐方式 |
|------|---------|
| 测试环境 | 绕过验证码 |
| 预发布环境 | 万能验证码 |
| 生产环境 | 图像识别+模拟滑动 |', 2, '答题提纲：
- ActionChains模拟按住滑块并水平移动
- 分段滑动加随机偏移模拟人工轨迹
- 测试环境建议让开发提供绕过机制
- 生产环境可用图像识别计算滑动距离

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1595, '15. 如何实现失败截图和录屏？', '用例执行失败时如何自动截图甚至录屏？你的框架是怎么实现的？', '["Web自动化(中等)", "失败截图", "录屏", "hook", "Allure"]', '### 失败自动截图

利用Pytest的hook机制，在用例失败时自动截取当前页面：

```python
@pytest.hookimpl(hookwrapper=True, tryfirst=True)
def pytest_runtest_makereport(item, call):
    outcome = yield
    report = outcome.get_result()
    if report.when == "call" and report.failed:
        drv = item.funcargs.get(''driver'')
        if drv:
            ts = time.strftime("%Y%m%d_%H%M%S")
            path = f"screenshots/{item.name}_{ts}.png"
            drv.save_screenshot(path)
            # 附加到Allure
            with open(path, ''rb'') as fh:
                allure.attach(fh.read(), "失败截图",
                              allure.attachment_type.PNG)
```

### 录屏方案

通过Chrome DevTools Protocol实现：

```python
# 开始录屏
drv.execute_cdp_cmd(''Page.startScreencast'', {
    ''format'': ''jpeg'', ''quality'': 60
})
# ... 执行测试操作 ...
# 停止录屏
drv.execute_cdp_cmd(''Page.stopScreencast'', {})
```

### 价值

- CI环境中无法实时观察浏览器，截图是还原现场的关键
- 录屏适合排查复杂的交互问题
- 截图自动附加到报告中，无需手动翻找', 2, '答题提纲：
- 利用Pytest hook在失败时自动截图
- 截图自动附加到Allure报告中
- 通过CDP协议实现浏览器录屏
- CI环境中截图是还原现场的关键手段

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1596, '16. 如何实现多浏览器兼容性测试？', '你的框架是如何实现同一套用例在多种浏览器上运行的？', '["Web自动化(中等)", "多浏览器", "兼容性", "fixture", "Selenium Grid"]', '### 方案一：命令行参数切换

```python
@pytest.fixture(scope="function")
def drv(request):
    name = request.config.getoption("--browser", default="chrome")
    if name == "firefox":
        d = webdriver.Firefox()
    elif name == "edge":
        d = webdriver.Edge()
    else:
        d = webdriver.Chrome()
    d.maximize_window()
    yield d
    d.quit()
```

执行：`pytest --browser=firefox`

### 方案二：parametrize多浏览器并发

```python
@pytest.fixture(params=["chrome", "firefox"])
def multi_drv(request):
    if request.param == "chrome":
        d = webdriver.Chrome()
    else:
        d = webdriver.Firefox()
    yield d
    d.quit()
```

每个参数值都会生成一组完整的用例执行。

### 方案三：Selenium Grid分布式

搭建Grid Hub + Node集群，用例通过RemoteWebDriver分发到不同浏览器节点并行执行。

### 对比

| 方案 | 适用场景 |
|------|---------|
| 命令行参数 | 手动指定某浏览器跑一遍 |
| parametrize | 自动遍历多个浏览器 |
| Selenium Grid | 大规模分布式并行 |', 2, '答题提纲：
- 命令行参数手动指定浏览器类型
- parametrize自动遍历多种浏览器
- Selenium Grid实现分布式并行
- 三种方案按规模灵活选择

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1597, '17. 如何处理页面跳转和新窗口切换？', '点击链接后打开了新窗口，Selenium中如何切换到新窗口进行操作？', '["Web自动化(中等)", "窗口切换", "句柄", "Selenium"]', '### 切换原理

每个浏览器窗口有唯一句柄，通过`window_handles`获取全部句柄后切换。

```python
# 记住当前窗口
origin = drv.current_window_handle

# 触发打开新窗口
drv.find_element(By.LINK_TEXT, "详情").click()

# 切到最新窗口
all_h = drv.window_handles
drv.switch_to.window(all_h[-1])

# 在新窗口操作...
assert "详情" in drv.title

# 关闭新窗口并切回
drv.close()
drv.switch_to.window(origin)
```

### 封装方法

```python
def switch_to_latest(self):
    """切到最新打开的窗口"""
    handles = self.drv.window_handles
    self.drv.switch_to.window(handles[-1])

def switch_by_title(self, keyword):
    """按标题关键词切换窗口"""
    for h in self.drv.window_handles:
        self.drv.switch_to.window(h)
        if keyword in self.drv.title:
            return True
    return False
```

### 注意事项

- 切换后需等待新窗口页面加载完成
- 用close()关闭不需要的窗口，避免句柄泄漏
- 操作完毕务必切回原始窗口', 2, '答题提纲：
- 通过window_handles获取所有窗口句柄
- switch_to.window切换到目标窗口
- 封装按标题或最新窗口切换方法
- 操作完毕关闭多余窗口并切回原始窗口

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1598, '18. 如何提高用例执行速度？', 'Web自动化用例执行很慢，你有哪些优化执行速度的经验？', '["Web自动化(中等)", "执行优化", "并发", "复用", "Pytest"]', '### 四大优化手段

**手段一：并发执行**

```bash
pytest -n 4    # 4个进程并行
```

**手段二：优化等待**

用显式等待替代固定sleep，设置合理的超时上限，避免无谓等待。

**手段三：复用浏览器**

```python
@pytest.fixture(scope="session")
def drv():
    d = webdriver.Chrome()
    yield d
    d.quit()
```

session级复用，用例间只清理Cookie和缓存，不重启浏览器。

**手段四：按需执行**

```python
pytest -m "smoke"    # 只跑冒烟用例
```

用mark标签分级，日常只跑核心用例，全量留给定时任务。

### 效果对比

| 优化项 | 预估提速 |
|--------|---------|
| 并发4进程 | 约60% |
| 显式替代sleep | 约20% |
| 复用浏览器 | 约30% |
| 按需执行 | 视范围而定 |

综合运用可将总耗时缩短一半以上。', 2, '答题提纲：
- 并发执行用pytest-xdist多进程并行
- 显式等待替代固定sleep减少空等
- session级复用浏览器避免反复启动
- 按标签分级只跑核心用例

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1599, '19. Selenium和Playwright有什么区别？如何选择？', 'Selenium和Playwright各有什么优劣？你在项目中是如何选择的？', '["Web自动化(中等)", "Selenium", "Playwright", "工具对比"]', '### 核心差异

| 维度 | Selenium | Playwright |
|------|----------|-----------|
| 生态 | 成熟，社区庞大 | 较新，发展迅速 |
| 语言支持 | Java/Python/C#/JS等 | Python/JS/Java/.NET |
| 等待机制 | 需手动写等待 | 自动等待，更智能 |
| 执行速度 | 较慢 | 明显更快 |
| 多上下文 | 需多实例 | 原生支持BrowserContext |
| 截图录屏 | 基础截图 | 内置录屏和Trace |
| 网络拦截 | 需代理 | 原生route API |

### Playwright示例

```python
from playwright.sync_api import sync_playwright

with sync_playwright() as pw:
    browser = pw.chromium.launch()
    page = browser.new_page()
    page.goto("https://example.com")
    page.click("#submit")   # 自动等待可点击
    browser.close()
```

### 选型建议

| 场景 | 推荐 |
|------|------|
| 新项目 | Playwright |
| 老项目维护 | Selenium |
| 复杂网络Mock | Playwright |
| 需要多语言支持 | Selenium |
| 追求执行效率 | Playwright |', 2, '答题提纲：
- Selenium生态成熟但速度较慢
- Playwright自动等待且执行更快
- Playwright原生支持录屏和网络拦截
- 新项目推荐Playwright，老项目继续Selenium

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1600, '20. Web自动化测试的最佳实践有哪些？', '结合你的项目经验，Web自动化测试有哪些值得推广的最佳实践？', '["Web自动化(中等)", "最佳实践", "POM", "用例设计"]', '### 八条实践准则

**1. 定位器稳定性**

优先用id，避免XPath绝对路径，推荐让开发加data-testid属性。

**2. 严格遵循POM**

每个页面一个PO类，定位器和操作封装在一起，用例只调方法。

**3. 等待策略**

全面使用显式等待，明确等待条件（可见、可点击），杜绝sleep。

**4. 断言要充分**

不只检查元素存在，还要校验文本、属性值、URL跳转等。

**5. 失败自动截图**

hook机制实现失败截图，附加到报告中方便回溯。

**6. 用例独立性**

每条用例独立运行，不依赖其他用例的执行结果或数据状态。

**7. 持续维护**

页面变更后及时更新PO类，定期清理失效用例。

**8. 分层管理**

冒烟、回归、全量分开管理，CI中只跑核心冒烟用例。

### 核心理念

没有放之四海皆准的方案，根据项目规模和团队能力灵活取舍，持续迭代优化才是关键。', 2, '答题提纲：
- 定位器优先id，避免绝对路径
- 严格遵循POM模式页面用例分离
- 全面使用显式等待杜绝sleep
- 用例独立性不依赖其他用例状态

同主题高频追问：
- 你在项目中使用的是什么Web自动化测试框架？选型时考虑了哪些因素？
- 请介绍一下你设计的Web自动化测试框架的分层架构和各层职责。
- 请解释一下POM（Page Object Model）模式的核心理念，以及如何用代码落地？
- Selenium提供了哪些元素定位方式？在实际项目中你优先使用哪几种？', 1, NOW(), NOW(), 0),
(1601, '1. 你在项目中使用的App自动化测试框架是什么？为什么选择它？', '你做App自动化测试时用的是什么框架？选型时主要考虑了什么？', '["App自动化(低)", "框架选型", "Appium", "Pytest", "POM"]', '### 技术选型

项目采用 **Appium + Pytest + POM** 的组合。

### 选择理由

| 维度 | 说明 |
|------|------|
| 跨平台 | 一套脚本同时覆盖Android和iOS |
| 协议统一 | 基于WebDriver协议，API与Selenium相近 |
| 学习成本 | 团队已有Web自动化经验，迁移顺畅 |
| 测试管理 | Pytest的fixture管理设备连接和应用启动 |
| 代码组织 | POM模式让页面元素与业务逻辑解耦 |

### 补充方案

对于纯Android场景且对速度要求高的项目，也会使用uiautomator2，它是纯Python实现，执行效率更高，但不支持iOS。

### POM在App中的价值

- 页面改版只改PO类
- 业务方法多用例复用
- Android和iOS可共享同一套用例逻辑', 2, '答题提纲：
- 采用Appium+Pytest+POM组合方案
- Appium跨平台一套代码覆盖双端
- 基于WebDriver协议与Selenium相近易迁移
- 纯Android场景可用uiautomator2提速

同主题高频追问：
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？
- 做Android自动化时如何获取应用的包名和启动Activity？', 1, NOW(), NOW(), 0),
(1602, '2. 请描述你设计的App自动化测试框架的整体架构', '请介绍一下你的App自动化框架的分层设计和各层职责。', '["App自动化(低)", "分层架构", "框架设计", "POM"]', '### 五层结构

```
project/
├── pages/        # 页面对象层
├── testcases/    # 测试用例层
├── base/         # 基础封装层
├── config/       # 设备配置层
├── utils/        # 工具类层
└── reports/      # 测试报告
```

| 层级 | 职责 |
|------|------|
| Page层 | 每个页面一个PO类，封装定位和业务操作 |
| TestCase层 | 编排测试场景，调用Page方法 |
| Base层 | driver初始化、滑动、截图、等待等公共方法 |
| Config层 | 管理desired_capabilities、包名、设备信息 |
| Utils层 | 日志、断言、数据库等辅助工具 |

### 设计优势

- 职责清晰：每层只做一件事
- 双平台兼容：Config层区分Android/iOS配置
- 易于扩展：新增页面只需添加PO类
- 工具复用：Utils层提供全局通用能力', 2, '答题提纲：
- 框架分为Page、TestCase、Base、Config、Utils五层
- Page层封装页面定位和操作
- Base层提供滑动截图等待等公共方法
- Config层管理双平台设备配置

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？
- 做Android自动化时如何获取应用的包名和启动Activity？', 1, NOW(), NOW(), 0),
(1603, '3. Appium的核心原理是什么？如何与App交互？', 'Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？', '["App自动化(低)", "Appium", "C/S架构", "UIAutomator2", "XCUITest"]', '### C/S架构

Appium采用客户端-服务端模式，工作流程如下：

1. 测试脚本向Appium Server发送HTTP请求
2. Server解析请求，转为对应平台的原生指令
3. Android端通过UIAutomator2、iOS端通过XCUITest操控App
4. 执行结果沿原路返回给脚本

### 连接配置

```python
caps = {
    "platformName": "Android",
    "deviceName": "emulator-5554",
    "appPackage": "com.demo.app",
    "appActivity": ".MainActivity",
    "automationName": "UiAutomator2"
}
drv = webdriver.Remote(''http://localhost:4723/wd/hub'', caps)
```

### 核心优势

| 优势 | 说明 |
|------|------|
| 无需改源码 | 通过系统级框架操控 |
| 跨平台 | 同一套API覆盖Android和iOS |
| 多语言 | 支持Python/Java/JS等客户端 |
| 生态丰富 | 社区插件和文档完善 |', 2, '答题提纲：
- Appium采用C/S架构通过HTTP通信
- Android端走UIAutomator2，iOS端走XCUITest
- 通过DesiredCapabilities配置设备和应用信息
- 核心优势是无需改源码即可跨平台自动化

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？
- 做Android自动化时如何获取应用的包名和启动Activity？', 1, NOW(), NOW(), 0),
(1604, '4. Android和iOS的元素定位方式有哪些？', 'Android和iOS平台分别支持哪些元素定位方式？优先级如何？', '["App自动化(低)", "元素定位", "Android", "iOS", "AppiumBy"]', '### Android定位方式

| 方式 | 说明 | 优先级 |
|------|------|--------|
| resource-id | 唯一标识，类似Web的id | 最高 |
| accessibility id | 对应content-desc属性 | 高 |
| uiautomator | UiSelector语法，功能丰富 | 中 |
| xpath | 通用但性能较差 | 低 |

```python
# id定位
drv.find_element(AppiumBy.ID, "com.demo:id/username")
# accessibility id
drv.find_element(AppiumBy.ACCESSIBILITY_ID, "登录按钮")
# uiautomator
drv.find_element(AppiumBy.ANDROID_UIAUTOMATOR,
    ''new UiSelector().text("登录")'')
```

### iOS定位方式

| 方式 | 说明 |
|------|------|
| accessibility id | 对应accessibility identifier |
| class name | 按控件类型 |
| predicate string | 类SQL条件查询 |
| class chain | 优化版xpath |

### 选择策略

优先id，其次accessibility id，xpath作为兜底手段。', 2, '答题提纲：
- Android优先用resource-id定位
- accessibility id双平台通用且稳定
- Android独有uiautomator支持UiSelector语法
- iOS独有predicate和class chain定位

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- 做Android自动化时如何获取应用的包名和启动Activity？', 1, NOW(), NOW(), 0),
(1605, '5. 如何获取App的包名和启动Activity？', '做Android自动化时如何获取应用的包名和启动Activity？', '["App自动化(低)", "包名", "Activity", "aapt", "adb"]', '### 三种获取方式

**方式一：aapt工具解析APK**

```bash
aapt dump badging app.apk | grep package
aapt dump badging app.apk | grep launchable-activity
```

**方式二：adb实时查看**

先手动启动App，然后查看当前焦点：

```bash
adb shell dumpsys window | grep mCurrentFocus
```

输出格式通常为 `com.demo.app/.MainActivity`，斜杠前是包名，后是Activity。

**方式三：Python脚本封装**

```python
import subprocess

def get_package_and_activity():
    out = subprocess.getoutput(
        "adb shell dumpsys window | grep mCurrentFocus")
    # 解析括号中的内容
    import re
    match = re.search(r''\\{(.+?)\\}'', out)
    if match:
        return match.group(1)
    return None
```

### 实践建议

用aapt分析APK后将包名和Activity写入配置文件，自动化执行时直接读取，避免每次手动查询。', 2, '答题提纲：
- aapt工具解析APK获取包名和Activity
- adb shell dumpsys实时查看当前焦点Activity
- Python脚本封装自动解析输出
- 配置写入文件避免每次手动查询

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1606, '6. 如何设计BasePage类封装公共操作？', 'App自动化中的BasePage类封装了哪些公共方法？与Web端的BasePage有何不同？', '["App自动化(低)", "BasePage", "封装", "滑动", "公共操作"]', '### 核心方法

App端BasePage除了常规的查找、点击、输入外，还需要封装移动端特有的滑动操作。

```python
class AppBasePage:
    def __init__(self, drv):
        self.drv = drv
        self._wait = WebDriverWait(drv, 10)

    def locate(self, locator, timeout=10):
        return WebDriverWait(self.drv, timeout).until(
            EC.presence_of_element_located(locator))

    def tap(self, locator):
        self.locate(locator).click()

    def write(self, locator, text):
        el = self.locate(locator)
        el.clear()
        el.send_keys(text)

    def read(self, locator):
        return self.locate(locator).text

    def swipe_up(self, duration=800):
        size = self.drv.get_window_size()
        x = size[''width''] * 0.5
        y1 = size[''height''] * 0.75
        y2 = size[''height''] * 0.25
        self.drv.swipe(x, y1, x, y2, duration)

    def swipe_to_find(self, locator, times=8):
        """边滑边找，返回是否找到"""
        for _ in range(times):
            if self._exists(locator):
                return True
            self.swipe_up()
        return False

    def _exists(self, locator):
        try:
            self.drv.find_element(*locator)
            return True
        except:
            return False
```

### 与Web端差异

| 差异点 | App端 | Web端 |
|--------|-------|-------|
| 滑动操作 | swipe方法 | 无 |
| 等待条件 | presence为主 | visibility为主 |
| 截图 | save_screenshot | 同 |
| iframe | 无 | switch_to.frame |', 2, '答题提纲：
- AppBasePage封装查找点击输入等基础操作
- 额外封装swipe_up和swipe_to_find滑动方法
- 等待条件以presence为主不同于Web的visibility
- 滑动查找是App端特有的高频操作

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1607, '7. 如何处理Toast提示信息的获取？', 'Android中的Toast提示信息转瞬即逝，自动化中如何捕获它的文本内容？', '["App自动化(低)", "Toast", "XPath", "uiautomator", "Android"]', '### 两种获取方式

**方式一：XPath定位Toast控件**

```python
def grab_toast(drv, timeout=5):
    loc = (AppiumBy.XPATH, "//*[@class=''android.widget.Toast'']")
    try:
        el = WebDriverWait(drv, timeout).until(
            EC.presence_of_element_located(loc))
        return el.text
    except:
        return None

# 使用
txt = grab_toast(drv)
assert "操作成功" in txt
```

**方式二：uiautomator按文本匹配**

```python
def check_toast(drv, keyword):
    el = drv.find_element(
        AppiumBy.ANDROID_UIAUTOMATOR,
        f''new UiSelector().textContains("{keyword}")'')
    return el.text
```

### 注意事项

| 要点 | 说明 |
|------|------|
| 时效性 | Toast显示时间短，操作后须立即获取 |
| 等待超时 | 设置较短的timeout避免空等 |
| 断言时机 | 建议在触发操作后第一时间断言 |
| iOS差异 | iOS无Toast概念，对应的是系统Alert |', 2, '答题提纲：
- XPath定位android.widget.Toast控件获取文本
- uiautomator按文本内容直接匹配Toast
- Toast显示时间短需操作后立即获取
- 设置较短的超时时间避免空等

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1608, '8. 如何实现滑动操作（上下左右滑动）？', 'App自动化中的上下左右滑动是如何实现的？坐标如何计算？', '["App自动化(低)", "滑动", "swipe", "坐标计算"]', '### 坐标计算原理

通过`get_window_size()`获取屏幕宽高，按比例算出起止坐标。

```python
class SwipeHelper:
    def __init__(self, drv):
        self.drv = drv
        s = drv.get_window_size()
        self.w = s[''width'']
        self.h = s[''height'']

    def up(self, dur=800):
        x = self.w * 0.5
        self.drv.swipe(x, self.h*0.75, x, self.h*0.25, dur)

    def down(self, dur=800):
        x = self.w * 0.5
        self.drv.swipe(x, self.h*0.25, x, self.h*0.75, dur)

    def left(self, dur=800):
        y = self.h * 0.5
        self.drv.swipe(self.w*0.8, y, self.w*0.2, y, dur)

    def right(self, dur=800):
        y = self.h * 0.5
        self.drv.swipe(self.w*0.2, y, self.w*0.8, y, dur)
```

### 参数调优

| 参数 | 建议 |
|------|------|
| 滑动距离 | 屏幕的50%-60%为宜 |
| duration | 500-1000ms，太快可能不触发 |
| 起止比例 | 避免贴边，留10%-20%余量 |
| 连续滑动 | 每次间隔适当sleep |

### 使用场景

- 列表翻页浏览
- 轮播图切换
- 滑动删除/解锁', 2, '答题提纲：
- 通过get_window_size获取屏幕尺寸计算坐标
- 封装上下左右四个方向的滑动方法
- 滑动距离取屏幕50%-60%为宜
- duration参数避免太快导致不触发

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1609, '9. 如何处理WebView和Native切换？', '混合App中如何在Native原生页面和WebView内嵌页面之间切换？', '["App自动化(低)", "WebView", "Native", "context切换", "混合App"]', '### 核心概念

混合App同时包含Native和WebView两种渲染方式，Appium通过切换context来操作不同区域。

### 切换实现

```python
def enter_webview(drv, timeout=10):
    """等待并切换到WebView"""
    WebDriverWait(drv, timeout).until(
        lambda d: len(d.contexts) > 1)
    for ctx in drv.contexts:
        if ''WEBVIEW'' in ctx:
            drv.switch_to.context(ctx)
            return ctx
    raise Exception("未找到WebView上下文")

def back_to_native(drv):
    """切回Native"""
    drv.switch_to.context(''NATIVE_APP'')
```

### 使用流程

```python
# 1. Native页面操作
drv.find_element(AppiumBy.ID, "com.demo:id/btn_web").click()

# 2. 进入WebView
enter_webview(drv)

# 3. WebView中用Web方式定位
drv.find_element(By.ID, "searchInput").send_keys("test")

# 4. 切回Native
back_to_native(drv)
drv.find_element(AppiumBy.ID, "com.demo:id/btn_next").click()
```

### 注意

- WebView加载需要时间，必须等待contexts数量变化
- WebView中可使用Web元素定位方式
- 切换前打印所有contexts便于调试', 2, '答题提纲：
- 通过contexts属性获取所有上下文
- WEBVIEW开头的context对应内嵌网页
- 切换后WebView中可用Web方式定位
- 必须等待contexts数量变化再切换

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1610, '10. 如何实现App的安装、卸载和启动？', '自动化测试中如何通过代码实现App的安装、卸载、启动和关闭？', '["App自动化(低)", "App安装", "adb", "DesiredCapabilities"]', '### 方式一：Desired Capabilities配置

```python
# 自动安装并启动
caps = {
    "platformName": "Android",
    "app": "/path/to/demo.apk",   # 指定APK自动安装
    "noReset": False,              # 清除App数据
    "fullReset": True              # 卸载后重装
}

# 直接启动已安装的App
caps = {
    "appPackage": "com.demo.app",
    "appActivity": ".MainActivity",
    "noReset": True                # 保留数据不清除
}
```

### 方式二：adb命令操控

```python
import subprocess

def install(apk):
    subprocess.run(f"adb install -r {apk}", shell=True)

def uninstall(pkg):
    subprocess.run(f"adb uninstall {pkg}", shell=True)

def launch(pkg, activity):
    subprocess.run(
        f"adb shell am start -n {pkg}/{activity}",
        shell=True)

def kill(pkg):
    subprocess.run(
        f"adb shell am force-stop {pkg}",
        shell=True)
```

### 建议

| 场景 | 做法 |
|------|------|
| 功能测试 | noReset=True保留数据 |
| 回归测试 | 每次重置保证独立性 |
| 安装验证 | fullReset=True卸载重装 |', 2, '答题提纲：
- DesiredCapabilities配置APK路径自动安装
- noReset和fullReset控制数据清除策略
- adb命令实现安装卸载启动关闭
- 不同测试场景选择不同的重置策略

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1611, '11. 如何处理权限弹窗（定位、相机、通知等）？', 'Android系统弹出的权限授权弹窗（相机、定位等），自动化中如何处理？', '["App自动化(低)", "权限弹窗", "autoGrantPermissions", "adb", "Android"]', '### 三种处理方案

**方案一：Capabilities自动授权（推荐）**

```python
caps = {
    "platformName": "Android",
    "appPackage": "com.demo.app",
    "appActivity": ".MainActivity",
    "autoGrantPermissions": True   # 自动授予全部权限
}
```

这是最简洁可靠的方式，启动App时系统自动放行所有权限请求。

**方案二：代码中手动点击允许**

```python
def dismiss_permission(drv):
    try:
        btn = drv.find_element(
            AppiumBy.ID,
            "com.android.packageinstaller:id/permission_allow_button")
        btn.click()
    except:
        pass

# 启动后立即调用
dismiss_permission(drv)
```

**方案三：adb预先授权**

```bash
adb shell pm grant com.demo.app android.permission.CAMERA
adb shell pm grant com.demo.app android.permission.ACCESS_FINE_LOCATION
```

### 推荐选择

| 方案 | 适用场景 |
|------|---------|
| autoGrantPermissions | 日常自动化首选 |
| 代码点击 | 需要精细控制时 |
| adb授权 | CI环境预置 |', 2, '答题提纲：
- autoGrantPermissions自动授权最推荐
- 代码中手动点击允许按钮适合精细控制
- adb pm grant命令预先授予指定权限
- 日常自动化首选Capabilities自动授权

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1612, '12. 如何实现列表滑动查找元素？', '长列表中目标元素不在当前屏幕，如何通过滑动找到并操作它？', '["App自动化(低)", "滑动查找", "列表", "循环滑动"]', '### 实现思路

循环执行"查找-滑动"直到找到目标或达到最大次数。

```python
def swipe_find_element(drv, locator, max_times=8):
    """滑动查找直到元素出现"""
    for i in range(max_times):
        try:
            return drv.find_element(*locator)
        except:
            swipe_up(drv)
    raise Exception(f"滑动{max_times}次仍未找到")

def swipe_find_by_text(drv, text, max_times=8):
    """按文本内容滑动查找"""
    for i in range(max_times):
        try:
            return drv.find_element(
                AppiumBy.ANDROID_UIAUTOMATOR,
                f''new UiSelector().text("{text}")'')
        except:
            swipe_up(drv)
    return None
```

### 使用示例

```python
el = swipe_find_by_text(drv, "目标商品")
if el:
    el.click()
else:
    pytest.skip("列表中未找到目标商品")
```

### 注意事项

| 要点 | 说明 |
|------|------|
| 设置上限 | 避免无限循环 |
| 滑动幅度 | 每次滑动不要过头 |
| 等待稳定 | 滑动后等页面停稳再查找 |
| 异常处理 | 找不到时给出明确提示 |', 2, '答题提纲：
- 循环执行查找和滑动直到找到目标
- 设置最大滑动次数避免无限循环
- 可用文本或定位器两种方式查找
- 滑动后需等待页面稳定再查找

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1613, '13. 如何实现多设备并发测试？', '如何在多台手机上同时执行自动化测试？需要解决哪些关键问题？', '["App自动化(低)", "多设备", "并发", "Appium Server", "端口管理"]', '### 架构设计

每台设备对应一个独立的Appium Server实例，通过不同端口区分。

### 启动多个Server

```bash
appium -p 4723 -bp 4724 -U device1
appium -p 4725 -bp 4726 -U device2
```

### fixture配置

```python
devices = [
    {"udid": "device1", "port": 4723, "sys_port": 8200},
    {"udid": "device2", "port": 4725, "sys_port": 8201},
]

@pytest.fixture(params=devices)
def drv(request):
    dev = request.param
    caps = {
        "platformName": "Android",
        "udid": dev["udid"],
        "appPackage": "com.demo.app",
        "appActivity": ".MainActivity",
        "systemPort": dev["sys_port"],
    }
    d = webdriver.Remote(
        f''http://localhost:{dev["port"]}/wd/hub'', caps)
    yield d
    d.quit()
```

### 关键问题

| 问题 | 解法 |
|------|------|
| 端口冲突 | 每个Server用不同端口 |
| systemPort | 每台设备分配不同值 |
| 数据隔离 | 各设备使用独立测试账号 |
| 结果汇总 | 各节点报告合并到Allure |', 3, '答题提纲：
- 每台设备启动独立的Appium Server
- 通过不同端口和systemPort避免冲突
- fixture参数化实现设备级别并发
- 各设备使用独立测试数据保证隔离

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1614, '14. 如何处理图片验证码？', 'App中遇到图片验证码时有哪些处理方案？各方案的适用场景是什么？', '["App自动化(低)", "验证码", "OCR", "打码平台", "测试绕过"]', '### 三种方案

**方案一：截图裁剪 + OCR识别**

```python
from PIL import Image
import pytesseract

def ocr_captcha(drv, locator):
    drv.save_screenshot("screen.png")
    el = drv.find_element(*locator)
    box = (el.location[''x''], el.location[''y''],
           el.location[''x''] + el.size[''width''],
           el.location[''y''] + el.size[''height''])
    crop = Image.open("screen.png").crop(box)
    return pytesseract.image_to_string(crop).strip()
```

**方案二：接入打码平台API**

将验证码图片base64编码后发送到第三方服务，返回识别结果。适合复杂验证码。

**方案三：测试环境绕过**

让开发提供万能验证码或关闭校验，这是最推荐的方式。

### 方案对比

| 方案 | 准确率 | 成本 | 推荐场景 |
|------|--------|------|---------|
| OCR | 中等 | 低 | 简单字符验证码 |
| 打码平台 | 高 | 付费 | 复杂图形验证码 |
| 测试绕过 | 100% | 无 | 测试环境首选 |', 3, '答题提纲：
- 截图裁剪后OCR识别适合简单验证码
- 打码平台API准确率高但有成本
- 测试环境推荐让开发提供绕过机制
- 根据验证码复杂度选择合适方案

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1615, '15. 如何实现Android和iOS双平台兼容？', '同一套自动化脚本如何同时兼容Android和iOS两个平台？', '["App自动化(低)", "双平台", "Android", "iOS", "兼容"]', '### 核心思路

抽象公共操作，差异化部分通过条件判断处理。

### 配置分离

```yaml
# config.yml
android:
  platformName: Android
  appPackage: com.demo.app
  appActivity: .MainActivity
ios:
  platformName: iOS
  bundleId: com.demo.app
```

### BasePage适配

```python
class DualBasePage:
    def __init__(self, drv):
        self.drv = drv
        self.os = drv.capabilities[''platformName'']

    def dual_locate(self, android_loc, ios_loc):
        """根据平台选择定位器"""
        if self.os == ''Android'':
            return self.drv.find_element(*android_loc)
        return self.drv.find_element(*ios_loc)
```

### Page层适配

```python
class LoginPage(DualBasePage):
    def __init__(self, drv):
        super().__init__(drv)
        if self.os == ''Android'':
            self._uid = (AppiumBy.ID, "com.demo:id/username")
        else:
            self._uid = (AppiumBy.ACCESSIBILITY_ID, "username")

    def input_uid(self, val):
        self.dual_locate(self._uid, self._uid).send_keys(val)
```

### 兼容要点

| 要点 | 说明 |
|------|------|
| 定位器差异 | Android用id，iOS用accessibility id |
| 手势差异 | 滑动坐标计算可能不同 |
| 弹窗差异 | 权限弹窗样式不同 |
| 公共逻辑 | 业务流程代码可共享 |', 3, '答题提纲：
- 配置文件分离Android和iOS设备参数
- BasePage根据platformName判断平台
- Page层为双平台定义不同定位器
- 业务流程代码尽量共享减少重复

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1616, '16. 如何实现失败重跑和失败截图？', 'App自动化中如何实现用例失败自动重跑和截图保存现场？', '["App自动化(低)", "失败重跑", "截图", "hook", "pytest-rerunfailures"]', '### 失败截图

通过Pytest hook在conftest.py中实现：

```python
@pytest.hookimpl(hookwrapper=True, tryfirst=True)
def pytest_runtest_makereport(item, call):
    outcome = yield
    report = outcome.get_result()
    if report.when == "call" and report.failed:
        drv = item.funcargs.get(''drv'')
        if drv:
            ts = time.strftime("%Y%m%d_%H%M%S")
            path = f"shots/{item.name}_{ts}.png"
            drv.save_screenshot(path)
            with open(path, ''rb'') as fh:
                allure.attach(fh.read(), "失败截图",
                              allure.attachment_type.PNG)
```

### 失败重跑

pytest.ini中配置：

```ini
[pytest]
reruns = 2
reruns_delay = 1
```

或对单条用例标注：

```python
@pytest.mark.flaky(reruns=3, reruns_delay=2)
def test_flaky_feature(drv):
    pass
```

### 组合效果

- 截图保留现场便于事后分析
- 重跑应对偶发的设备卡顿或网络抖动
- 两者结合大幅提升CI稳定性', 2, '答题提纲：
- Pytest hook实现失败自动截图
- 截图附加到Allure报告便于回溯
- pytest-rerunfailures实现失败自动重跑
- 截图加复跑组合提升CI稳定性

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1617, '17. 如何进行弱网络测试？', 'App自动化中如何模拟弱网络环境进行测试？有哪些常用手段？', '["App自动化(低)", "弱网络", "网络模拟", "Charles", "adb"]', '### 三种模拟方式

**方式一：Appium API**

```python
# 断网
drv.set_network_connection(0)
# 执行操作，验证离线提示
drv.find_element(AppiumBy.ID, "com.demo:id/refresh").click()
assert "网络异常" in drv.find_element(
    AppiumBy.ID, "com.demo:id/msg").text
# 恢复网络
drv.set_network_connection(6)
```

网络类型常量：0=无网络，2=仅WiFi，4=仅数据，6=WiFi+数据。

**方式二：代理工具限速**

在Capabilities中配置Charles/Fiddler代理：

```python
caps = {
    "proxy": {
        "proxyType": "manual",
        "httpProxy": "192.168.1.100:8888",
    }
}
```

在Charles中设置Throttle Settings模拟高延迟、高丢包。

**方式三：adb tc命令**

```bash
# 增加500ms延迟
adb shell tc qdisc add dev wlan0 root netem delay 500ms
# 恢复
adb shell tc qdisc del dev wlan0 root netem
```

### 对比

| 方式 | 精度 | 易用性 |
|------|------|--------|
| Appium API | 粗粒度 | 简单 |
| 代理工具 | 精细 | 需配置 |
| adb tc | 精细 | 需root |', 3, '答题提纲：
- Appium API切换网络类型模拟断网
- Charles代理工具精细控制延迟和丢包
- adb tc命令直接修改网络参数需root
- 根据测试精度需求选择合适方式

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1618, '18. 如何获取App性能数据（CPU、内存、流量）？', '自动化过程中如何采集App的CPU占用、内存消耗和网络流量数据？', '["App自动化(低)", "性能监控", "adb", "CPU", "内存"]', '### 采集方案

通过adb命令获取各项性能指标：

```python
import subprocess

class PerfCollector:
    def __init__(self, pkg):
        self.pkg = pkg

    def cpu(self):
        out = subprocess.getoutput(
            f"adb shell top -n 1 | grep {self.pkg}")
        parts = out.split()
        return parts[2] if len(parts) > 2 else "N/A"

    def memory(self):
        out = subprocess.getoutput(
            f"adb shell dumpsys meminfo {self.pkg}")
        for line in out.split(''\\n''):
            if ''TOTAL'' in line:
                kb = int(line.split()[1])
                return f"{kb/1024:.1f} MB"
        return "N/A"
```

### 使用流程

```python
collector = PerfCollector("com.demo.app")

# 测试前记录基线
base_mem = collector.memory()

# 执行测试操作...

# 测试后对比
curr_mem = collector.memory()
print(f"内存: {base_mem} -> {curr_mem}")
```

### 关注指标

| 指标 | 命令 | 关注点 |
|------|------|--------|
| CPU | adb shell top | 占用百分比 |
| 内存 | dumpsys meminfo | TOTAL值 |
| 流量 | /proc/net/xt_qtaguid | 收发字节数 |

### 建议

- 测试前后各采集一次做对比
- 长时间运行场景定时采集形成趋势
- 设置阈值断言，超标即报警', 3, '答题提纲：
- adb shell top获取CPU占用率
- dumpsys meminfo获取内存消耗
- 测试前后采集数据做对比分析
- 设置阈值断言超标即报警

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1619, '19. 如何实现App启动时间测试？', '如何用自动化手段测量App的冷启动时间？', '["App自动化(低)", "启动时间", "adb", "性能测试"]', '### 测量方法

利用`adb shell am start -W`命令获取启动耗时：

```python
import subprocess
import re

def measure_launch(pkg, activity):
    """测量单次启动时间（毫秒）"""
    subprocess.run(
        f"adb shell am force-stop {pkg}", shell=True)
    out = subprocess.getoutput(
        f"adb shell am start -W -n {pkg}/{activity}")
    match = re.search(r''TotalTime:\\s*(\\d+)'', out)
    return int(match.group(1)) if match else None
```

### 多次采样取均值

```python
times = []
for i in range(5):
    t = measure_launch("com.demo.app", ".MainActivity")
    times.append(t)
    print(f"第{i+1}次: {t}ms")

avg = sum(times) / len(times)
print(f"平均启动时间: {avg:.0f}ms")
assert avg < 3000, f"启动时间{avg:.0f}ms超过3秒阈值"
```

### 冷启动 vs 热启动

| 类型 | 说明 | 测量方式 |
|------|------|---------|
| 冷启动 | 进程不存在，从零创建 | force-stop后再start |
| 热启动 | 进程在后台，恢复到前台 | 按Home键后再切回 |

### 建议

- 至少采样5次取均值
- 分别测试冷启动和热启动
- 与历史版本对比发现退化', 3, '答题提纲：
- adb shell am start -W获取启动耗时
- 多次采样取均值保证数据稳定
- 区分冷启动和热启动分别测量
- 与历史版本对比发现性能退化

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0),
(1620, '20. App自动化测试的最佳实践有哪些？', '结合项目经验，App自动化测试有哪些值得推广的最佳实践？', '["App自动化(低)", "最佳实践", "POM", "用例设计", "CI"]', '### 十条实践准则

**1. 定位稳定性**

优先resource-id，避免xpath索引定位，多用text或content-desc。

**2. 显式等待**

全面使用WebDriverWait，杜绝固定sleep。

**3. 用例独立性**

每条用例独立运行，测试前重置App状态。

**4. 异常处理**

妥善处理权限弹窗、网络异常、崩溃等场景，失败自动截图。

**5. POM模式**

页面元素与业务逻辑分离，一个页面一个PO类。

**6. 数据驱动**

测试数据外部管理，支持参数化批量执行。

**7. CI集成**

连接真机或云测平台，定时执行冒烟测试，失败及时通知。

**8. 性能监控**

关注启动时间、内存、CPU，提前发现性能退化。

**9. 日志管理**

记录操作日志和设备日志，便于问题定位。

**10. 分层管理**

冒烟、回归、专项测试分开，按场景选择执行范围。

### 核心理念

根据项目特点灵活调整策略，持续迭代优化框架，没有一成不变的方案。', 2, '答题提纲：
- 定位优先resource-id避免索引xpath
- 全面使用显式等待杜绝固定sleep
- 用例独立运行测试前重置App状态
- CI集成真机定时冒烟失败自动通知

同主题高频追问：
- 你做App自动化测试时用的是什么框架？选型时主要考虑了什么？
- 请介绍一下你的App自动化框架的分层设计和各层职责。
- Appium的核心工作原理是什么？测试脚本是如何与手机App进行交互的？
- Android和iOS平台分别支持哪些元素定位方式？优先级如何？', 1, NOW(), NOW(), 0);

-- 4) 题库-题目关联
INSERT INTO `question_bank_question` (`questionBankId`, `questionId`, `userId`)
VALUES
(31, 1561, 1),
(31, 1562, 1),
(31, 1563, 1),
(31, 1564, 1),
(31, 1565, 1),
(31, 1566, 1),
(31, 1567, 1),
(31, 1568, 1),
(31, 1569, 1),
(31, 1570, 1),
(31, 1571, 1),
(31, 1572, 1),
(31, 1573, 1),
(31, 1574, 1),
(31, 1575, 1),
(31, 1576, 1),
(31, 1577, 1),
(31, 1578, 1),
(31, 1579, 1),
(31, 1580, 1),
(31, 1581, 1),
(31, 1582, 1),
(31, 1583, 1),
(31, 1584, 1),
(31, 1585, 1),
(31, 1586, 1),
(31, 1587, 1),
(31, 1588, 1),
(31, 1589, 1),
(31, 1590, 1),
(31, 1591, 1),
(31, 1592, 1),
(31, 1593, 1),
(31, 1594, 1),
(31, 1595, 1),
(31, 1596, 1),
(31, 1597, 1),
(31, 1598, 1),
(31, 1599, 1),
(31, 1600, 1),
(31, 1601, 1),
(31, 1602, 1),
(31, 1603, 1),
(31, 1604, 1),
(31, 1605, 1),
(31, 1606, 1),
(31, 1607, 1),
(31, 1608, 1),
(31, 1609, 1),
(31, 1610, 1),
(31, 1611, 1),
(31, 1612, 1),
(31, 1613, 1),
(31, 1614, 1),
(31, 1615, 1),
(31, 1616, 1),
(31, 1617, 1),
(31, 1618, 1),
(31, 1619, 1),
(31, 1620, 1);

-- 5) 校验
-- SELECT COUNT(*) cnt, SUM(answer LIKE '%```%') code, ROUND(AVG(CHAR_LENGTH(answer))) avg_len FROM `question` WHERE `id` BETWEEN 1561 AND 1620;


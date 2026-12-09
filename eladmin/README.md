<h1 style="text-align: center">ELADMIN 后台管理系统</h1>

#### 项目简介
一个基于 Spring Boot 2.7.18 、 Mybatis-Plus、 JWT、Spring Security、Redis、Vue的前后端分离的后台管理系统

**开发文档：**  [https://eladmin.vip](https://eladmin.vip)

**体验地址** [在线演示（MyBatis-Plus 版）](https://eladmin.vip/demo/)

**账号密码：** `admin / 123456`

#### 项目源码

| github                                 |   gitee  |
|--------------------------------------| --- |
| https://github.com/elunez/eladmin-mp |  https://gitee.com/elunez/eladmin-mp   |

#### VPS推荐
<a href="https://bwh81.net/aff.php?aff=70876" target="_blank">
<img src="https://eladmin.vip/images/banner/bwg.jpeg" style="width: 435px;border-radius: 2px;" alt="帮瓦工">
</a>

使用优惠码: `BWHNCXNVXV`，可获得 6.81% 的折扣， [查看介绍](https://eladmin.vip/pages/040101/)
#### 主要特性
- 使用最新技术栈，社区资源丰富。
- 高效率开发，代码生成器可一键生成前后端代码
- 支持数据字典，可方便地对一些状态进行管理
- 支持接口限流，避免恶意请求导致服务层压力过大
- 支持接口级别的功能权限与数据权限，可自定义操作
- 自定义权限注解与匿名接口注解，可快速对接口拦截与放行
- 对一些常用地前端组件封装：表格数据请求、数据字典等
- 前后端统一异常拦截处理，统一输出异常，避免繁琐的判断
- 支持在线用户管理与服务器性能监控，支持限制单用户登录
- 支持运维管理，可方便地对远程服务器的应用进行部署与管理

####  系统功能
- 用户管理：提供用户的相关配置，新增用户后，默认密码为123456
- 角色管理：对权限与菜单进行分配，可根据部门设置角色的数据权限
- 菜单管理：已实现菜单动态路由，后端可配置化，支持多级菜单
- 部门管理：可配置系统组织架构，树形表格展示
- 岗位管理：配置各个部门的职位
- 字典管理：可维护常用一些固定的数据，如：状态，性别等
- 系统日志：记录用户操作日志与异常日志，方便开发人员定位排错
- SQL 监控：使用 Druid 监控数据库访问性能。生产环境默认关闭监控台，启用方式见[生产环境 Druid 监控台](../README.md#生产环境-druid-监控台)。
- 定时任务：整合Quartz做定时任务，加入任务日志，任务运行情况一目了然
- 代码生成：高灵活度生成前后端代码，减少大量重复的工作任务
- 邮件工具：配合富文本，发送html格式的邮件
- 亚马逊S3云存储：支持市面上大多数对象存储，兼容亚马逊S3协议，如七牛云，阿里云等
- 支付宝支付：整合了支付宝支付并且提供了测试账号，可自行测试
- 服务监控：监控服务器的负载情况
- 运维管理：一键部署你的应用

#### 代码生成目录

前端路径填写相对于 `eladmin-web/src/views` 的目录，例如 `system/report`。旧配置中的绝对路径只用于提取 `src/views` 下的相对目录。页面生成到该目录的 `index.vue`，API 文件生成到 `eladmin-web/src/api`。ZIP 下载沿用相同的前后端目录结构。

未配置的表可以直接预览和下载 ZIP。生成器默认使用表注释作为接口名称，注释为空时使用表名。后端模块为 `eladmin-system`，Java 包为 `vip.eladmin.generated`，前端视图目录为 `generated/<表名>`。作者默认为 `ELADMIN`，可通过 `generator.default-author` 配置。生成到项目目录前需先保存生成配置。

在表列表中勾选需要导出的表，点击「批量下载」，即可下载包含所有选中表前后端代码的 ZIP。支持跨页选择，每次最多下载 100 张表。遇到生成校验失败或输出路径冲突时，页面会提示原因，修正后可以重新下载。

在线生成默认使用当前工作目录附近的 `eladmin` 后端项目和同级的 `eladmin-web`。项目位于其他位置时，可在服务端配置 `generator.backend-root` 和 `generator.frontend-root`。

#### 工具管理权限

代码生成、邮件工具和支付宝工具分别要求 `generator:manage`、`email:manage` 和 `alipay:manage`。初始 SQL 已把这些标识配置在对应菜单上。

升级已有实例时，如需保留非管理员角色的工具访问权限，请在菜单管理中为对应菜单填写权限标识，并保持该菜单对相关角色的授权。受影响的用户重新登录后即可获取权限。支付宝同步返回和异步通知继续使用回调验签。

数据库脚本执行要求 `database:execute`，初始 SQL 已在「数据库管理」下添加该按钮权限。升级已有实例时，可在该菜单下新增权限标识为 `database:execute` 的按钮，并单独授权给需要执行脚本的角色。通过页面执行脚本的角色还需要数据库列表权限 `database:list`，授权后重新登录生效。

#### 定时任务注册

定时任务只执行显式注册的方法。内置的 `testTask.run`、`testTask.run1` 和 `testTask.run2` 已在 `QuartzTasksConfig` 注册，已有任务记录可继续使用。

自定义任务请在 Spring 配置中声明一个 `QuartzTaskRegistration` Bean，将原有的 Bean 名称、方法名称绑定到相应的 Spring Bean 方法。例如，可以在自定义配置类中注册一个无参任务。

```java
@Bean
public QuartzTaskRegistration reportTaskRun(ReportTask task) {
    return QuartzTaskRegistration.withoutArguments("reportTask", "run", task::run);
}
```

接收一个字符串参数的方法使用 `withStringArgument` 注册。参数留空时匹配无参任务，填写非空参数时匹配字符串任务。升级时请先注册确认仍需运行的自定义任务，保持原有名称和参数形式即可继续使用。应用启动时会跳过未注册或参数不匹配的任务。

#### 在线会话升级

升级全部后端实例后，旧版 Redis 在线会话会失效，用户需要重新登录。旧会话键按原有效期过期，升级无需清空 Redis。在线用户接口仅返回会话标识和展示信息，强退接口接收列表中的会话标识。

#### 登录密码升级

登录和改密按 UTF-8 字节计算密码长度，最多允许 72 字节。升级前，请确认至少一位拥有 `user:edit` 权限的管理员能用符合长度要求的密码登录。仍在使用超长密码的账号应在升级前改密。升级后可由该管理员在用户管理中重置密码。

#### SMTP 凭据配置

启用邮件功能前，为所有后端实例设置相同的 `SMTP_CREDENTIAL_KEY`。使用 `openssl rand -base64 16` 生成密钥，再通过环境变量注入。公共的 `application.yml` 会将该变量绑定到 `smtp.credential-key`。密钥需要持续保存，应用重启时使用同一个值。未配置密钥时，保存 SMTP 凭据和发送邮件会报错。

升级后，请在「工具管理 → 邮件管理」重新填写并保存 SMTP 密码或授权码。旧 DES 凭据不会迁移。保存后，数据库使用新密钥加密凭据，查询配置时只返回非敏感字段。凭据保存成功后，修改其他配置时可以留空密码栏。更换密钥后需要再次填写并保存 SMTP 密码。

#### 数据库运维连接目标

数据库运维只支持 MySQL 和 P6Spy 包装的 MySQL 地址，不支持 DNS SRV。新增、修改、测试连接和执行 SQL 脚本都需要目标命中允许列表。开发环境（`application-dev.yml`）默认仅允许本机 `127.0.0.1:3306` 和 `localhost:3306`；生产环境（`application-prod.yml`）默认留空禁用，升级前请通过环境变量 `JDBC_MAINTENANCE_ALLOWED_TARGETS`（对应 `maintenance.jdbc.allowed-targets`）设置允许列表，多个规则用逗号分隔。系统自身的数据源仍使用原配置。

- IP 或网段加端口，例如 `192.168.10.20:3306`、`192.168.10.0/24:3306`；IPv6 地址使用方括号，例如 `[fd00::20]:3306`、`[fd00::]/64:3306`。
- 域名加端口，例如 `db.internal:3306`、`rm-xxx.mysql.rds.aliyuncs.com:3306`。负载均衡、容灾和主从连接使用到的每个主机和端口都需要配置。
- 建立 TCP 连接前会自动校验实际解析出的 IP，拒绝未指定地址、链路本地地址（含云元数据地址）、组播地址，以及非 `localhost` 域名解析到的回环地址。

已保存的 JDBC 地址可继续使用，连接前会按当前配置重新校验。使用回环地址访问本机数据库时，单独登记对应地址和端口即可。

#### 项目结构
项目采用模块化单体架构，结构如下：

- `eladmin-common` 为公共底座模块，包含通用注解（含 `@Log`）、日志/限流切面、跨模块 SPI 接口（`api`）、全局异常、基础配置、`LoginUser` 上下文与通用工具类

- `eladmin-system` 为系统核心模块，包含认证鉴权（`auth`）、RBAC 权限（用户/角色/菜单/部门/岗位）、字典与操作日志

- `eladmin-modules` 为可插拔扩展业务模块聚合：
  - `eladmin-gen` 代码生成模块
  - `eladmin-quartz` 定时任务模块
  - `eladmin-maint` 运维部署模块
  - `eladmin-tools` 第三方工具模块（邮件、亚马逊S3云存储、本地存储、支付宝）

- `eladmin-server` 为启动与装配模块，包含 `EladminApplication` 启动类、全局配置、系统监控与统一授权入口，也是最终打包部署的可执行模块

#### 详细结构

```
- eladmin-common 公共底座模块（vip.eladmin.common.*）
    - annotation 通用注解（含 @Log、@DataScope、@Limit、@AnonymousAccess 等）
    - api 跨模块 SPI 接口（UserApi、MailApi、TokenAuthApi、DataScopeProvider）
    - aspect 日志与限流切面（LogAspect、LimitAspect）
    - base 实体基类（BaseEntity）
    - config 通用配置（MyBatis-Plus、Web、Redis、Redisson、线程池、权限拦截）
    - constant 公共常量（ElConstant、CacheKey）
    - enums 公共枚举
    - exception 全局异常处理与异常类
    - model 上下文与事件模型（LoginUser、LogRecordEvent、MailMessage、PageResult 等）
    - utils 通用工具类（SecurityUtils、StringUtils、RedisUtils、ExcelUtil、FileUtil 等）
- eladmin-system 系统核心模块（vip.eladmin.system.*）
    - auth 认证与令牌管理（config、token、service）
    - controller / service / mapper / model / enums / listener
- eladmin-modules 扩展业务模块聚合
    - eladmin-gen 代码生成模块（vip.eladmin.gen.*）
    - eladmin-quartz 定时任务模块（vip.eladmin.quartz.*）
    - eladmin-maint 运维部署模块（vip.eladmin.maint.*）
    - eladmin-tools 第三方工具模块（vip.eladmin.tools.*：邮件、S3云存储、本地存储、支付宝）
- eladmin-server 启动服务模块（vip.eladmin.*）
    - EladminApplication / SystemRunner
    - controller / service / model（统一授权入口 AuthController、系统与缓存监控 MonitorController）
```

#### 特别鸣谢

- 感谢 [PanJiaChen](https://github.com/PanJiaChen/vue-element-admin) 大佬提供的前端模板

- 感谢 [Moxun](https://github.com/moxun1639) 大佬提供的前端 Curd 通用组件

- 感谢 [zhy6599](https://gitee.com/zhy6599) 大佬提供的后端运维管理相关功能

- 感谢 [j.yao.SUSE](https://github.com/everhopingandwaiting) 大佬提供的匿名接口与Redis限流等功能

#### 项目捐赠
项目的发展离不开你的支持，请作者喝杯咖啡吧☕  [Donate](https://eladmin.vip/pages/030101/)

#### 反馈交流
- QQ交流群：891137268 、947578238、659622532

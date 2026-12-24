# ELADMIN MyBatis-Plus Back End

English | [简体中文](README.md)

ELADMIN uses Spring Boot 4.1.4, MyBatis-Plus, JWT, Spring Security and Redis with a separate [Vue front end](../eladmin-web/README.en.md). See the [project overview](../README.en.md) for the full stack and quick start.

- Source code: [GitHub](https://github.com/elunez/eladmin-mp) · [Gitee](https://gitee.com/elunez/eladmin-mp)
- [Developer documentation (Chinese)](https://eladmin.vip)
- [Online demo (MyBatis-Plus edition)](https://eladmin.vip/demo/) — sign in as `admin` with password `123456`.

## Local Development

1. Install JDK 17+ (JDK 17 / 21 LTS recommended), Maven, MySQL and Redis. Open [pom.xml](pom.xml) in your IDE.
2. Initialize MySQL with [eladmin.sql](../sql/eladmin.sql). If you enable Quartz clustering, also import [quartz.sql](../sql/quartz.sql).
3. The `dev` profile is active by default. Configure MySQL and Redis in [application-dev.yml](eladmin-server/src/main/resources/config/application-dev.yml) and [application.yml](eladmin-server/src/main/resources/config/application.yml).
4. Run [EladminApplication](eladmin-server/src/main/java/vip/eladmin/EladminApplication.java) in the `eladmin-server` module.

Before enabling `prod`, set `JWT_BASE64_SECRET` as described in [JWT Secret in Production](../README.en.md#jwt-secret-in-production).

## Key Features

- Generate front-end and back-end code together. Reuse table components for data fetching and dictionaries for status labels.
- Apply rate limits to protect services from excessive requests. Use annotations to enforce permissions or allow anonymous access.
- Control access to individual APIs and restrict the data each role can see.
- Handle errors consistently across the front end and back end.
- Manage online users, limit each account to a single session and monitor server performance.

## System Functions

| Area | Capabilities |
| --- | --- |
| Users | Create and configure accounts. The default initial password is `123456`. |
| Roles | Assign permissions and menus and set department-level data access. |
| Menus | Configure dynamic routes and nested menus on the server. |
| Departments and positions | Manage the organization in a tree table and define positions for each department. |
| Dictionaries | Maintain shared values such as status and gender. |
| Logs | Review user operations and exceptions for troubleshooting. |
| SQL monitoring | Monitor database performance with Druid. The console is disabled in production by default. See [Druid Console in Production](../README.en.md#druid-console-in-production). |
| Scheduled tasks | Schedule jobs with Quartz and inspect execution logs. |
| Code generation | Customize generated front-end and back-end code. |
| Email | Compose HTML email with a rich text editor. |
| Object storage | Use Amazon S3 or compatible providers such as Qiniu and Alibaba Cloud. |
| Payments | Test Alipay integration with a test account. |
| Server monitoring | Track server load. |

## Code Generation

Enter a path relative to `eladmin-web/src/views`, such as `system/report`. For legacy absolute paths, the generator uses only the part after `src/views`. It writes the page to `index.vue` in the selected directory and API files to `eladmin-web/src/api`. ZIP downloads preserve the same front-end and back-end directory structure.

You can preview code and download a ZIP before saving a table's settings. The generator uses the table comment as the API name, falling back to the table name if the comment is empty. The defaults are:

| Setting | Default |
| --- | --- |
| Back-end module | `eladmin-system` |
| Java package | `vip.eladmin.generated` |
| View directory | `generated/<table_name>` |
| Author | `ELADMIN` (override with `generator.default-author`) |

Save the settings before generating files directly in the project. By default, the server looks for the `eladmin` project near its working directory and for `eladmin-web` alongside it. To use other locations, set `generator.backend-root` and `generator.frontend-root` on the server.

To download code for multiple tables, select up to 100 tables across pages and click **批量下载** (Batch Download). The ZIP includes both front-end and back-end code for all selected tables. If validation fails or output paths conflict, correct the problem shown on the page and try again.

## Tool Permissions

The initial SQL script assigns these permissions to the corresponding menu items:

| Tool | Permission |
| --- | --- |
| Code generator | `generator:manage` |
| Email | `email:manage` |
| Alipay | `alipay:manage` |

When upgrading, set these permissions in Menu Management and keep the menu items assigned to any non-admin roles that need access. Users must sign in again for changes to take effect. Alipay still verifies signatures on both synchronous returns and asynchronous notifications.

Running database scripts requires `database:execute`. The initial SQL script defines this button permission under Database Management. On existing installations, add the button there and grant it only to roles that need to run scripts. To run scripts through the UI, roles also need `database:list`. Users must sign in again after the permissions change.

## Registering Scheduled Tasks

The scheduler runs only explicitly registered methods. `QuartzTasksConfig` already registers `testTask.run`, `testTask.run1` and `testTask.run2`, so existing records for these tasks remain valid.

For a custom task, declare a `QuartzTaskRegistration` bean in your Spring configuration. Map the existing bean and method names to the corresponding Spring bean method. For example, to register a task with no arguments:

```java
@Bean
public QuartzTaskRegistration reportTaskRun(ReportTask task) {
    return QuartzTaskRegistration.withoutArguments("reportTask", "run", task::run);
}
```

Use `withStringArgument` for a method that takes one string. A blank parameter selects the no-argument method. A nonblank value selects the string method. Before upgrading, register the custom tasks you still need using their existing names and argument signatures. At startup, the application skips tasks with missing registrations or mismatched arguments.

## Session Upgrades

After all back-end instances have been upgraded, existing Redis sessions become invalid and users must sign in again. Old keys expire on their original schedule, so you can leave Redis intact. The online user API returns only session IDs and display information. To force a logout, pass the session ID from that list.

## Password Length on Upgrade

Sign-in and password changes enforce a limit of 72 UTF-8 bytes. Before upgrading, make sure at least one administrator with `user:edit` can sign in with a password within this limit. Users with longer passwords should change them before the upgrade. Afterwards, that administrator can reset passwords in User Management.

## SMTP Credentials

Before enabling email, generate a key with `openssl rand -base64 16` and set the same `SMTP_CREDENTIAL_KEY` environment variable on every back-end instance. The shared `application.yml` maps it to `smtp.credential-key`. Store the key securely and reuse it across restarts. Without it, saving SMTP credentials and sending email both fail.

After upgrading, open **工具管理 → 邮件管理** (Tools → Email Management) and save the SMTP password or authorization code again. Legacy DES credentials are not migrated. The application encrypts credentials with the new key before storing them in the database. Configuration queries return only non-sensitive fields. Once saved, you can leave the password blank when editing other settings. If you rotate the key, enter and save the SMTP password again.

## Project Structure

The back end is a modular monolith. `eladmin-common` provides shared infrastructure, including the `LoginUser` context. `eladmin-system` implements authentication and role-based access control for users, roles, menus, departments and positions. It also manages dictionaries and operation logs.

`eladmin-modules` groups optional business modules. `eladmin-server` assembles them with the core system, supplies global configuration and exposes authentication and monitoring endpoints. Package and deploy this module as the executable application.

### Package Layout

```text
eladmin-common (vip.eladmin.common.*)
    annotation    Shared annotations (@Log, @DataScope, @Limit, @AnonymousAccess)
    api           Cross-module interfaces (UserApi, MailApi, TokenAuthApi, DataScopeProvider)
    aspect        Logging and rate limiting (LogAspect, LimitAspect)
    base          Base entity (BaseEntity)
    config        MyBatis-Plus, web, Redis, Redisson, thread pools and access control
    constant      Shared constants (ElConstant, CacheKey)
    enums         Shared enumerations
    exception     Exception types and global handlers
    model         Context and event types (LoginUser, LogRecordEvent, MailMessage, PageResult)
    utils         Utilities (SecurityUtils, StringUtils, RedisUtils, ExcelUtil, FileUtil)
eladmin-system (vip.eladmin.system.*)
    auth          Authentication and token management (config, token, service)
    controller / service / mapper / model / enums / listener
eladmin-modules
    eladmin-gen     Code generation (vip.eladmin.gen.*)
    eladmin-quartz  Scheduled tasks (vip.eladmin.quartz.*)
    eladmin-tools   Email, S3, local storage and Alipay (vip.eladmin.tools.*)
eladmin-server (vip.eladmin.*)
    EladminApplication / SystemRunner
    controller / service / model
        AuthController       Authentication
        MonitorController    System and cache monitoring
```

## Credits

- Front-end template: [PanJiaChen](https://github.com/PanJiaChen/vue-element-admin)
- Generic CRUD components: [Moxun](https://github.com/moxun1639)
- Anonymous endpoints and Redis rate limiting: [j.yao.SUSE](https://github.com/everhopingandwaiting)

## Support the Project

[Donate to ELADMIN](https://eladmin.vip/pages/030101/) (Chinese page)

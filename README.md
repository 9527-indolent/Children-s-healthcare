# 儿童智慧医护管理系统（课程演示版）

软件工程 2402 班 第九组 · 2026 年 12 月

本仓库保留最终演示版的源代码、构建配置、数据库初始化脚本和测试脚本。课程项目文档在课程材料包中，未随本仓库提交。

仓库地址：<https://github.com/9527-indolent/Children-s-healthcare>

本仓库为纯源码版本，不包含课程材料包中的离线依赖、已编译产物、测试结果和界面截图；源码可通过 Maven 重新构建。

## 1. 目录结构

| 目录/文件 | 说明 |
|---|---|
| `src/main/java` | Spring Boot 后端 Java 源码 |
| `src/main/resources/static` | Vue 3 前端页面、脚本、样式和本地 vendor |
| `src/main/resources/schema.sql` | 数据库表结构 |
| `src/main/resources/application.yml` | 应用配置 |
| `src/test` | JUnit 测试源码 |
| `scripts` | 接口、专项和 UI 验证脚本 |
| `pom.xml` | Maven 工程描述 |
| `init_database.sql` | MySQL 数据库和账号初始化脚本 |
| `.mvn`、`mvnw`、`mvnw.cmd` | Maven Wrapper |
| `README.md` | 本说明 |

不包含：`lib/`、`test-lib/`、`tools/`、`target/`、`test-results/`、`screenshots/`。

## 2. 运行环境

- Windows 10/11 64 位（课程验证环境）
- JDK 17
- MySQL 8.0，MySQL80 服务处于运行状态
- Maven 3.9+，也可以直接使用仓库自带的 Maven Wrapper
- Chrome / Edge 最新版访问 <http://127.0.0.1:8080>
- 运行时不需要外网；前端 Vue、Vue Router、ECharts 已放在本地静态目录
- 不依赖 Redis、Nginx 或外部支付、短信、HIS/LIS 接口

## 3. 初始化数据库

以 MySQL root 身份执行 `init_database.sql`，创建 `childcare_demo` 数据库和 `childcare` 账号。应用启动时会自动建表并补齐演示数据。

```sql
CREATE DATABASE IF NOT EXISTS childcare_demo
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE USER IF NOT EXISTS 'childcare'@'localhost' IDENTIFIED BY 'Childcare@2026';
CREATE USER IF NOT EXISTS 'childcare'@'127.0.0.1' IDENTIFIED BY 'Childcare@2026';
GRANT ALL PRIVILEGES ON childcare_demo.* TO 'childcare'@'localhost';
GRANT ALL PRIVILEGES ON childcare_demo.* TO 'childcare'@'127.0.0.1';
FLUSH PRIVILEGES;
```

## 4. 构建与启动

在项目根目录执行：

```bat
mvnw.cmd -Dmaven.test.skip=true spring-boot:run
```

Linux / macOS：

```bash
./mvnw -Dmaven.test.skip=true spring-boot:run
```

也可以先打包，再启动生成的 jar：

```bat
mvnw.cmd -Dmaven.test.skip=true package
java -jar target\childcare-demo-1.0.0.jar
```

启动成功后，用 Chrome 或 Edge 打开 <http://127.0.0.1:8080>。

演示当天建议重启应用，让当日预约、号源和候诊数据按当前日期刷新。

> 说明：`src/test` 使用 JUnit 6 与 JUnit Platform Launcher，原课程材料中的单元测试通过离线 `test-lib` 执行；本仓库已去除这些离线测试依赖。构建主程序时使用 `-Dmaven.test.skip=true`。

## 5. 演示账号

| 账号 | 姓名 | 角色 | 用途 |
|---|---|---|---|
| parent1 | 王女士 | 家长 | 家长端首页、预约、记录、生长曲线 |
| parent2 | 李先生 | 家长 | 家长提醒与检查报告 |
| nurse1 | 李护士 | 护士 | 签到分诊、候诊队列、档案补充 |
| doctor1 | 周医生 | 儿科医生 | 接诊、处方校验、规则试用 |
| doctor2 | 林医生 | 儿科医生 | 第二医生工作台对照 |
| deptadmin1 | 张主任 | 科室管理员 | 排班、规则审核、科室报表、审计 |
| sysadmin1 | 系统管理员 | 系统管理员 | 账号、规则维护、系统配置、全院审计 |
| nurse2 / doctor3 / parent3 | — | 第二科室演示 | 儿童保健科登录与数据范围对照 |

所有演示账号口令均为 `123456`。

## 6. 测试说明

- **单元测试**：源码位于 `src/test`；课程材料中的最终测试结果为 38 条通过。
- **接口/专项**：`scripts/api_integration_tests.py`、`api_admin_rule_tests.py`、`api_registration_tests.py`、`api_deactivation_tests.py`、`api_subject_tests.py`。
- **UI 验证**：`scripts/ui_verify_subject_features.py` 等脚本，使用无头 Chrome + CDP。
- **原测试口径**：单元 38、接口/专项 105、UI 41，共 184 项；测试结果、离线测试依赖和截图不随本纯源码仓库提交。

运行上述脚本前，需要先启动应用，且本机具备相应 Python、Chrome 等运行环境。

## 7. 功能边界

本演示版包含儿童电子健康档案、儿童用药安全校验、生长发育评价、预约与就诊（排班号源、签到分诊、候诊队列）、家长线上服务（绑定、提醒、检查报告、生长曲线）、权限与安全审计六大模块。

不包含 Redis、JWT、真实支付、短信、HIS/LIS、微信小程序、在线咨询、档案合并、检查申请回写等外部或远期功能；药品规则、生长标准、儿童档案和检查报告均为课程合成数据，不用于临床。

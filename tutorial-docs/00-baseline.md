# 第 00 步：在 IDEA 新建 Java 21 项目并初始化 Git 仓库

> 本步只完成空项目、Git 仓库和构建记录框架，不包含任何 Spring 依赖、Maven 模块或业务代码。

## 1. 本步目标

1. 用 IntelliJ IDEA 新建一个 Java 项目，构建工具选择 Maven，JDK 选择 21。
2. 生成最小 `pom.xml` 和 IDEA 示例类 `Main`，作为仓库的真实起点。
3. 初始化 Git 仓库，添加适用于 Java/Maven/IDEA 的 `.gitignore`。
4. 创建项目简介 `README.md` 和构建记录目录 `tutorial-docs/`。
5. 提交基线。

## 2. 非目标

1. 不添加 Spring Boot、Spring Cloud、数据库或消息队列依赖。
2. 不创建 `backend/`、`frontend/`、`infrastructure/` 等工程目录。
3. 不编写任何业务代码。`Main` 只是 IDEA 生成的示例类，下一步会删除。
4. 不配置 Maven Wrapper，不建立聚合、BOM 或 Parent。

## 3. 前置条件

1. 已安装 IntelliJ IDEA。
2. 已安装 JDK 21。本机路径：

```text
/usr/lib/jvm/java-21-openjdk-amd64
```

3. 已安装 Git。

确认 JDK 版本：

```bash
/usr/lib/jvm/java-21-openjdk-amd64/bin/java -version
```

预期：

```text
openjdk version "21.0.13.1" 2026-11-17
OpenJDK Runtime Environment (build 21.0.13.1+2-1-26.04.1-Ubuntu)
OpenJDK 64-Bit Server VM (build 21.0.13.1+2-1-26.04.1-Ubuntu, mixed mode, sharing)
```

## 4. 新增或修改的文件

```text
BareZen-SaaS/
├── .gitignore
├── .idea/
│   ├── .gitignore
│   ├── encodings.xml
│   ├── inspectionProfiles/Project_Default.xml
│   ├── misc.xml
│   └── vcs.xml
├── pom.xml
├── src/main/java/com/barezen/Main.java
├── README.md
└── tutorial-docs/
    ├── README.md
    ├── 00-baseline.md
    └── COMMIT_LEDGER.md
```

说明：

1. `.idea/` 中只提交共享配置。`workspace.xml`、`compiler.xml`、`jarRepositories.xml` 由 `.gitignore` 排除。
2. 初始 `pom.xml` 坐标是 IDEA 生成的结果：`com.barezen:saas:1.0-SNAPSHOT`，`maven.compiler.source/target` 为 21。下一步会改为正式坐标 `com.barezen.saas:barezen-saas:1.0.0-SNAPSHOT`。

## 5. 执行命令

### 5.1 在 IDEA 中新建项目

1. 打开 IntelliJ IDEA，选择 **New Project**。
2. 左侧生成器选择 **Java**，构建系统（Build system）选择 **Maven**。
3. Name 填 `BareZen-SaaS`，Location 选择项目父目录，使项目根目录为 `BareZen-SaaS/`。
4. JDK 选择已安装的 21：`/usr/lib/jvm/java-21-openjdk-amd64`。如果列表中没有，选择 **Add JDK** 后指定该路径。
5. GroupId 填 `com.barezen`，ArtifactId 填 `saas`，Version 保持 `1.0-SNAPSHOT`。
6. 点击 **Create**。IDEA 生成 `pom.xml`、`src/main/java/com/barezen/Main.java` 和 `.idea/` 配置。

### 5.2 初始化 Git 仓库

在项目根目录执行：

```bash
git init -b master
```

### 5.3 添加 `.gitignore`

在项目根目录创建 `.gitignore`，内容至少包含：

```text
target/
.idea/modules.xml
.idea/jarRepositories.xml
.idea/compiler.xml
.idea/workspace.xml
*.iml
*.iws
*.ipr
```

### 5.4 创建项目简介与构建记录

1. 根目录 `README.md` 写项目简介、当前状态、技术栈、架构概览和仓库结构。
2. 创建 `tutorial-docs/README.md`、`tutorial-docs/00-baseline.md`、`tutorial-docs/COMMIT_LEDGER.md`。

### 5.5 提交基线

```bash
git add .gitignore .idea pom.xml src README.md tutorial-docs
git commit -m "chore: 提交仓库初始基线"
```

不使用 `git add -A`，避免误加入未跟踪的本地文件。

## 6. 预期输出

`pom.xml` 的关键内容：

```xml
<groupId>com.barezen</groupId>
<artifactId>saas</artifactId>
<version>1.0-SNAPSHOT</version>

<properties>
    <maven.compiler.source>21</maven.compiler.source>
    <maven.compiler.target>21</maven.compiler.target>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
</properties>
```

`git status --short` 提交前应显示本步文件；提交后应为空（`docs/` 是未跟踪的设计文档目录，
内容被 `.gitignore` 排除，状态中可能显示为 `?? docs/`，不影响本步）。

`git log --oneline -1` 预期：

```text
<hash> chore: 提交仓库初始基线
```

## 7. 验证命令

在 JDK 21 下执行基线构建：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
mvn -q -DskipTests package
java -version
```

预期：

1. Maven 退出码为 0。
2. `java -version` 第一行为 `openjdk version "21.0.13.1"`。
3. `target/` 下生成 `saas-1.0-SNAPSHOT.jar`，该目录被 `.gitignore` 排除。

验证提交：

```bash
git log -1 --format='%H %s'
git status --short
```

## 8. 常见问题

**Maven 使用了 JDK 24。**
本机 `mvn` 默认可能运行在更高的 JDK 上。执行 Maven 命令前必须执行第 7 节的 `export`，
用 `mvn -version` 确认 `Java version: 21.0.13.1`。

**IDEA 新建项目后目录名不是 `BareZen-SaaS`。**
在 Location 中选择父目录，Name 填 `BareZen-SaaS`，让项目根目录直接是 `BareZen-SaaS/`。
如果目录名不同，可在关闭 IDEA 后重命名，再重新打开。

**`.idea/workspace.xml` 出现在 `git status` 中。**
`.gitignore` 没有生效或规则缺失。确认 `.gitignore` 包含 `.idea/workspace.xml`，再执行 `git status`。

**`docs/` 一直显示为未跟踪。**
`docs/TECH_STACK.md` 是正式文档，将在第 01 步纳入 Git。本步不处理 `docs/`。

**提交信息里出现 Co-authored-by 或其他 AI 署名。**
删除该行，提交说明只保留中文短句。

## 9. 提交说明

```text
提交说明：chore: 提交仓库初始基线
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    chore: 提交仓库初始基线
    44debf7

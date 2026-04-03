# 第 01 步：建立 Maven 聚合与版本基线

> 本步只完成 Maven 工程骨架和版本管理，不包含任何公共代码、网关或业务服务。

## 1. 本步目标

1. 删除 IDEA 生成的示例类 `Main`，把工程坐标改为 `com.barezen.saas:barezen-saas:1.0.0-SNAPSHOT`。
2. 生成 Maven Wrapper，固定 Maven 3.9.12。
3. 建立三层构建关系：根聚合 → Backend 聚合 → BOM / Parent。
4. 在 BOM 中导入 Spring Boot 4.0.10、Spring Cloud 2025.1.5、Spring Cloud Alibaba 2025.1.0.0。
5. 在 Parent 中统一 Java 21、UTF-8、编译参数、Surefire/Failsafe 和 JDK 版本检查。
6. 把 `docs/TECH_STACK.md` 纳入版本管理。

## 2. 非目标

1. 不创建公共模块、契约模块、网关和业务服务。
2. 不引入任何业务依赖（JPA、MyBatis、Redis、RabbitMQ 等）。
3. 不启用 `spring-boot-maven-plugin`，本步还没有可执行服务。
4. 不创建数据库、Compose 或前端工程。

## 3. 前置条件

1. 已完成第 00 步，基线提交存在。
2. JDK 21 可用：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

3. 本机已安装 Maven 3.9.12（仅用于生成 Wrapper，之后统一使用 `./mvnw`）。

## 4. 新增或修改的文件

```text
BareZen-SaaS/
├── mvnw                                   新增
├── mvnw.cmd                               新增
├── .mvn/wrapper/maven-wrapper.properties  新增
├── pom.xml                                重写为根聚合
├── backend/
│   ├── pom.xml                            新增，Backend 聚合
│   ├── bom/pom.xml                        新增，统一 BOM
│   └── parent/pom.xml                     新增，统一 Parent
├── docs/TECH_STACK.md                     纳入 Git
└── tutorial-docs/
    ├── 01-maven-foundation.md             新增
    ├── README.md                          更新步骤索引
    └── COMMIT_LEDGER.md                   回填第 00 步哈希
```

删除：

```text
src/main/java/com/barezen/Main.java        IDEA 示例类
```

## 5. 执行命令

### 5.1 删除示例代码

```bash
git rm src/main/java/com/barezen/Main.java
rm -rf src
```

### 5.2 生成 Maven Wrapper

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
mvn wrapper:wrapper -Dmaven=3.9.12
```

生成后检查 `.mvn/wrapper/maven-wrapper.properties`。本机 Maven 设置会把发行包地址指向阿里云镜像，
该镜像下载失败时改为 Maven 中央仓库：

```properties
wrapperVersion=3.3.4
distributionType=only-script
distributionUrl=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.12/apache-maven-3.9.12-bin.zip
```

### 5.3 建立根聚合

根 `pom.xml` 只负责项目坐标、版本属性和 Backend 聚合，不写业务依赖：

```xml
<groupId>com.barezen.saas</groupId>
<artifactId>barezen-saas</artifactId>
<version>1.0.0-SNAPSHOT</version>
<packaging>pom</packaging>

<modules>
    <module>backend</module>
</modules>
```

版本属性：

```xml
<spring-boot.version>4.0.10</spring-boot.version>
<spring-cloud.version>2025.1.5</spring-cloud.version>
<spring-cloud-alibaba.version>2025.1.0.0</spring-cloud-alibaba.version>
```

根 POM 的 `build/plugins` 中启用 `maven-enforcer-plugin`，要求 Java `[21,22)`、Maven `[3.9,)`。
放在根 POM 是为了让所有子模块（包括 Backend、BOM、Parent）都继承检查。

### 5.4 建立 Backend 聚合

`backend/pom.xml` 的 `parent` 指向根 POM，自身只列模块：

```xml
<modules>
    <module>bom</module>
    <module>parent</module>
</modules>
```

后续步骤会按顺序追加 `platform`、`contracts`、`gateway`、`services`。

### 5.5 建立 BOM

`backend/bom/pom.xml` 只做 `dependencyManagement`，导入三个上游 BOM：

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-dependencies</artifactId>
    <version>${spring-boot.version}</version>
    <type>pom</type>
    <scope>import</scope>
</dependency>
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-dependencies</artifactId>
    <version>${spring-cloud.version}</version>
    <type>pom</type>
    <scope>import</scope>
</dependency>
<dependency>
    <groupId>com.alibaba.cloud</groupId>
    <artifactId>spring-cloud-alibaba-dependencies</artifactId>
    <version>${spring-cloud-alibaba.version}</version>
    <type>pom</type>
    <scope>import</scope>
</dependency>
```

BOM 是依赖版本唯一来源；服务不直接继承 BOM。

### 5.6 建立 Parent

`backend/parent/pom.xml` 继承根 POM，导入内部 BOM，并统一以下配置：

1. `maven-compiler-plugin`：`release=21`、`-parameters`、UTF-8。
2. `maven-surefire-plugin` 与 `maven-failsafe-plugin`：单元测试与集成测试。
3. `spring-boot-maven-plugin` 只放在 `pluginManagement`，由网关和服务自行启用。
4. `dependencyManagement` 导入 `com.barezen.saas:barezen-bom`。

### 5.7 纳入技术栈文档

```bash
git add docs/TECH_STACK.md
```

### 5.8 验证

```bash
./mvnw -version
./mvnw verify
```

## 6. 预期输出

`./mvnw -version`：

```text
Apache Maven 3.9.12 (848fbb4bf2d427b72bdb2471c22fced7ebd9a7a1)
Maven home: /home/lin/.m2/wrapper/dists/apache-maven-3.9.12/6068d197
Java version: 21.0.13.1, vendor: Ubuntu, runtime: /usr/lib/jvm/java-21-openjdk-amd64
Default locale: zh_CN, platform encoding: UTF-8
OS name: "linux", version: "7.0.0-44-generic", arch: "amd64", family: "unix"
```

`./mvnw verify` 末尾：

```text
[INFO] Reactor Summary for BareZen-SaaS 1.0.0-SNAPSHOT:
[INFO]
[INFO] BareZen-SaaS ....................................... SUCCESS [  0.225 s]
[INFO] BareZen-SaaS BOM ................................... SUCCESS [  0.010 s]
[INFO] BareZen-SaaS Parent ................................ SUCCESS [  0.152 s]
[INFO] BareZen-SaaS Backend ............................... SUCCESS [  0.002 s]
[INFO]
[INFO] BUILD SUCCESS
```

## 7. 验证命令

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"

./mvnw -version
./mvnw verify
```

补充确认：

```bash
java -version
git status --short
```

`git status --short` 中不应出现 `target/`。

## 8. 常见问题

**Wrapper 下载发行包失败。**
先把镜像地址换成本步给出的 Maven 中央仓库地址，再执行 `./mvnw -version`。不要在失败时删除 Wrapper 文件。

**`requireJavaVersion` 报错，提示当前是 24。**
没有设置 `JAVA_HOME`。每条新终端都先执行第 3 节的 `export`，再用 `./mvnw -version` 确认 Java 版本是 21。

**`./mvnw` 没有执行权限。**
执行 `chmod +x mvnw`。

**Maven 提示找不到 `barezen-bom`。**
单独构建某个子模块时使用 `-am`，例如 `./mvnw -pl backend/parent -am verify`。BOM 必须先于 Parent 解析。

**BOM 与 Parent 出现循环继承。**
检查三条边：`backend` 聚合 `bom` 和 `parent`；`bom`、`parent` 的 `parent` 都是根 POM；
`parent` 只通过 `dependencyManagement` 导入 `bom`。不要写成 Parent 继承 BOM。

**`docs/` 一直是未跟踪状态。**
`docs/TECH_STACK.md` 需要 `git add`。

## 9. 提交说明

```text
提交说明：build: 建立 Maven 聚合与版本基线
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    build: 建立 Maven 聚合与版本基线
    12d1414

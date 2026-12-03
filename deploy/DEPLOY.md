# MyselfBlog 从零部署到 Linux

> 一份按真实部署过程写成的教程。每一步都写清了「做什么」和「为什么」，并在出过问题的地方留下了现场记录。
>
> **验证环境**：Ubuntu 26.04 LTS / OpenJDK 17.0.21 / MySQL 8.4.13 / nginx 1.28.3 / 内存 3.3GB
> **本例是本地虚拟机**。部署到公网前，请配置域名和 HTTPS，只在云安全组放行需要的入站端口。不要把 Spring Boot 或 MySQL 端口暴露到公网。

---

## 全景

一次部署由四段组成，顺序不能乱：

```mermaid
flowchart LR
    A[准备环境<br/>JDK/MySQL/nginx] --> B[初始化数据<br/>建库建表]
    B --> C[投放产物<br/>jar + 配置]
    C --> D[托管运行<br/>systemd + nginx]
    D --> E[验收]
```

先用一张表看清各组件的位置和职责：

| 组件 | 运行在 | 监听 | 职责 |
|---|---|---|---|
| nginx | Linux 服务器 | `80`（HTTP）、`443`（HTTPS） | 对外入口、静态图片、反向代理 |
| Spring Boot | 宿主机 | `127.0.0.1:9191` | 业务逻辑，只接受本机转发 |
| MySQL | 宿主机 | `127.0.0.1:3306` | 数据存储，只接受本机连接 |

**为什么后两者只监听回环**：让 Spring Boot 和 MySQL 只监听 `127.0.0.1`，外部客户端只能访问 nginx。配置好 HTTPS 后，80 端口只用于跳转到 443。

---

## 第 1 章 环境

### 1.1 先看清机器有什么

```bash
cat /etc/os-release | grep PRETTY_NAME
java -version 2>&1 | head -1
mysql --version
nginx -v
ip -4 addr show | grep inet
grep -E "MemTotal|MemAvailable" /proc/meminfo
```

最后两条分别拿 IP 和内存。IP 后面访问、`scp`、nginx 配置都要用，先记下来。

| 项 | 要求 | 不满足会怎样 |
|---|---|---|
| JDK | 17 | 字节码版本不兼容，启动直接报错 |
| MySQL | 8.0+（8.4 也可以） | 5.7 / MariaDB 建表报 `Unknown collation: 'utf8mb4_0900_ai_ci'` |
| 内存 | ≥ 2GB | 1GB 需要把 `-Xmx512m` 降到 256m |

### 1.2 缺什么装什么

```bash
sudo apt update
sudo apt install -y openjdk-17-jdk-headless mysql-server nginx
```

---

> **现场 01｜`hostname` 和 `free -h` 居然不存在**
>
> 第一次探测环境时用了最顺手的两条命令，结果：
>
> ```
> hostname: command not found
> free: invalid option -- 'h'
> ```
>
> 精简版 Ubuntu 镜像没有 `hostname` 包，`free` 也是裁剪过的版本。
>
> **替代方案**：`ip -4 addr show | grep inet` 拿 IP，`grep MemTotal /proc/meminfo` 拿内存。
>
> 教训：在陌生镜像上，越基础的命令越可能缺失。`/proc` 下的文件反而是最稳的。

---

## 第 2 章 时区

```bash
sudo timedatectl set-timezone Asia/Shanghai
sudo systemctl restart mysql
```

```bash
date
sudo mysql -u root -p -e "SELECT NOW();"
```

两条输出必须一致。

### 为什么这是第一步

表里有两种时间来源：

| 字段 | 谁生成的 | 取哪个时区 |
|---|---|---|
| `sign_time`、`update_time`（`DEFAULT CURRENT_TIMESTAMP`） | MySQL 服务器 | **数据库进程的时区** |
| 文章发布时间、评论时间（`LocalDateTime.now()`） | JVM | **JVM 的时区** |

系统是 UTC 时，这两者会差 8 小时，而且混在同一个库里——用户注册显示凌晨 3 点，文章却是上午 11 点。

JDBC URL 里那个 `serverTimezone=Asia/Shanghai` 只管驱动侧的转换，既管不了 JVM 的 `now()`，也管不了 MySQL 执行 `CURRENT_TIMESTAMP` 时的取值。

---

> **现场 02｜`sudo mysql` 进不去**
>
> ```
> $ sudo mysql
> ERROR 1045 (28000): Access denied for user 'root'@'localhost' (using password: NO)
> ```
>
> `sudo` 拿到的只是操作系统的 root 权限，MySQL 还有自己独立的账号体系。这台机器的 root 账号被设成了**密码认证**，而不是 Ubuntu 默认的 socket 免密。
>
> 正确写法是带上 `-p`，交互式输入密码：
>
> ```bash
> sudo mysql -u root -p
> ```
>
> 教训：`sudo mysql` 能进只是 Ubuntu 的默认行为，不是通用规律。装 MySQL 时如果提示设置过密码，就一定会走密码认证。

---

## 第 3 章 数据库

### 3.1 建库和账号

先生成此应用专用的强随机密码，替换 SQL 中两处占位文本。不要使用示例文本作为密码。

```bash
sudo mysql -u root -p
```

```sql
CREATE DATABASE blogmessage CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE USER 'bloguser'@'localhost' IDENTIFIED BY '替换为同一个强随机密码';
CREATE USER 'bloguser'@'127.0.0.1' IDENTIFIED BY '替换为同一个强随机密码';

GRANT ALL PRIVILEGES ON blogmessage.* TO 'bloguser'@'localhost';
GRANT ALL PRIVILEGES ON blogmessage.* TO 'bloguser'@'127.0.0.1';
FLUSH PRIVILEGES;
```

```sql
SELECT user, host FROM mysql.user WHERE user = 'bloguser';
```

必须返回**两行**，缺一行后面就会出问题。

### 3.2 为什么是两个账号

MySQL 的账号标识是 `用户名@来源主机`，而 `localhost` 和 `127.0.0.1` 在它眼里是**两个不同的来源**。更麻烦的是，MySQL 默认 `skip_name_resolve = OFF`，会对连进来的 IP 做**反向 DNS 解析**：

- 命令行 `mysql -u bloguser` → 走 Unix socket → 识别为 `localhost`
- JDBC `jdbc:mysql://127.0.0.1:3306` → 走 TCP → 反解后**也被识别为 `localhost`**

所以只建 `@'127.0.0.1'`，两种情况都连不上。两个都建，怎么连都能匹配。

### 3.3 应用用 bloguser，不用 root

| | root | bloguser |
|---|---|---|
| 权限范围 | 所有库，能改 `mysql.user`，能 `DROP DATABASE` | 只有 `blogmessage` 一个库 |
| 万一 SQL 注入 | 整个数据库服务器沦陷 | 最多丢博客数据 |

配置文件里的 `spring.datasource.password` 填的是 **bloguser 的密码**。

---

> **现场 03｜账号明明建了，还是 Access denied**
>
> ```
> $ mysql -u bloguser -p blogmessage -e "SELECT 1;"
> ERROR 1045 (28000): Access denied for user 'bloguser'@'localhost' (using password: YES)
> ```
>
> **第一次误判**：以为是客户端走了 Unix socket，于是建议加 `-h 127.0.0.1` 强制 TCP。这不对——MySQL 会把 `127.0.0.1` 反向解析成 `localhost`，加不加 `-h` 结果一样。
>
> **真正原因**：账号只建了 `@'127.0.0.1'`，而 MySQL 认定来源是 `localhost`，两条记录对不上。
>
> **正解**：补建 `@'localhost'` 账号，两个并存。
>
> 教训：看到 `Access denied for user 'xxx'@'某主机'` 时，**先看它报的是哪个主机**，而不是先怀疑密码。报错里的主机名就是 MySQL 眼里的真实来源。

---

> **现场 04｜把本机数据库凭据填到了服务器**
>
> 服务器和开发机是两个独立的 MySQL 实例。生产配置应使用本节创建的 `bloguser` 和独立密码，而不是开发机的 root 凭据。排查时核对用户名、连接地址和配置文件权限，不要打印或粘贴实际凭据。

---

## 第 4 章 打包

```powershell
.\mvnw.cmd -B clean verify
```

产物：`target/MyselfBlog-0.0.1-SNAPSHOT.jar`

请从**干净的 Git checkout** 构建，不要把开发机的 `src/main/resources/application.yml` 放进去；被 Git 忽略的配置仍可能被 Maven 打进 jar。部署使用下文的外部配置。

---

## 第 5 章 上传

```powershell
scp target/MyselfBlog-0.0.1-SNAPSHOT.jar 用户@主机IP:/tmp/app.jar
scp deploy/config/application-example.yml        用户@主机IP:/tmp/application.yml
scp deploy/blog.service                  用户@主机IP:/tmp/
scp deploy/nginx.conf                    用户@主机IP:/tmp/
scp sql/init-blog-config.sql             用户@主机IP:/tmp/
```

```bash
ls -l /tmp/app.jar /tmp/application.yml /tmp/blog.service /tmp/nginx.conf /tmp/init-blog-config.sql
```

五个都在才算传完。`/tmp` 重启会清空，它只是中转站。

---

> **现场 05｜少了一个反斜杠**
>
> ```
> $ scp deploy\blog\.service 用户@主机IP:/tmp/
> scp: stat local "deploy/blog.service": No such file or directory
> ```
>
> `blog.service` 中间多打了一个 `\`。Windows 路径分隔符和文件名的点容易混，尤其来回切换 PowerShell 和 Linux 终端时。
>
> 教训：`scp` 一次传多个文件时，传完必须 `ls` 确认数量。少一个不会立刻报错，等到 `systemctl` 找不到 unit 才发现，就多绕一圈。

---

## 第 6 章 目录与运行用户

```bash
sudo mkdir -p /opt/myselfblog/config /opt/myselfblog/uploads /var/log/myselfblog

sudo useradd --system --no-create-home --home-dir /opt/myselfblog --shell /usr/sbin/nologin blog

sudo chown -R blog:blog /opt/myselfblog /var/log/myselfblog
sudo chmod 755 /opt/myselfblog

sudo mv /tmp/app.jar         /opt/myselfblog/app.jar
sudo install -o blog -g blog -m 600 /tmp/application.yml /opt/myselfblog/config/application.yml
sudo chown blog:blog /opt/myselfblog/app.jar
```

目录结构会长成这样：

```
/opt/myselfblog/
├── app.jar                        ← spring-boot fat jar
├── config/
│   └── application.yml            ← systemd 显式指定的生产配置
└── uploads/                       ← 上传的图片，属主 blog
```

**不用 root 跑 JVM**：Java 进程被打穿时，攻击者拿到的只是一个没有登录 shell、没有 sudo 权限的系统账号，而不是整台机器。

`uploads` 目录 755 + 属主 `blog`，nginx 的 worker 用户（`www-data`）能读，应用能写，两边都满足。

---

## 第 7 章 数据初始化

两条路选一条，**不能混用**。

### 路线 A：全新开始

```bash
mysql -u bloguser -p --default-character-set=utf8mb4 blogmessage < /tmp/init-blog-config.sql
mysql -u bloguser -p blogmessage -e "show tables;"
```

应当 10 张表：

```
blog_config   category   comment_message   essay_like   essay_message
essay_tag     register_email_code   reset_email_code   tag   usermessage
```

### 路线 B：迁移本机数据

在开发机用 `mysqldump -u root -p --default-character-set=utf8mb4 --single-transaction blogmessage --result-file=blogmessage.sql` 导出数据库，并备份图片目录。备份包含用户数据，请限制文件权限，不要提交到 Git。先在**未执行初始化脚本的空库**演练导入，核对表、文章和图片，再安排生产切换；部署不需要删除已有数据库。

```bash
test -s /tmp/blogmessage.sql && mysql -u bloguser -p --default-character-set=utf8mb4 blogmessage < /tmp/blogmessage.sql
```

---

## 第 8 章 生产配置

```bash
sudo nano /opt/myselfblog/config/application.yml
```

只改四处：

| 位置 | 填什么 |
|---|---|
| `spring.datasource.password` | 为 `bloguser` 设置的独立密码 |
| `spring.mail.username` | 完整 QQ 邮箱地址 |
| `spring.mail.password` | QQ 邮箱的 **SMTP 授权码**（不是登录密码） |
| `server.servlet.session.cookie.secure` | 仅在本机或私网 HTTP 演练时设为 `false`；启用 HTTPS 后设为 `true` |

模板已包含运行所需的配置。systemd 使用 `--spring.config.location` 指定此生产配置，不读取 jar 内的 `application.yml`。不要把填写完的配置提交到 Git。

### 改完必须修回属主

```bash
sudo chown blog:blog /opt/myselfblog/config/application.yml
sudo chmod 600 /opt/myselfblog/config/application.yml
```

---

> **现场 07｜`sed -i` 把文件属主改成了 root**
>
> 用 `sudo sed -i '7s/.../.../'` 改密码，命令成功、内容也对，但应用依然连不上数据库。
>
> 原因：`sed -i` 的实现是"写临时文件 → 重命名覆盖"，新文件的属主是执行者（root）。原文件是 `blog:blog` + `600`，替换后变成 `root:root` + `600`，**`blog` 用户读不到**。
>
> 早期没有显式指定外部配置时，应用可能退回 jar 内的配置，现象和密码填错一样。当前 unit 显式指定配置文件；文件缺失或不可读应先检查启动日志与文件权限。
>
> 教训：凡是 `sudo` 参与的文件操作，改完都要 `ls -l` 看一眼属主。这一条能省掉大量"明明是改对了却没用"的困惑。

---

### YAML 的引号陷阱

数据库密码和 SMTP 授权码建议写为 YAML 单引号字符串，如 `password: '替换为实际密码'`。值本身若含单引号，用两个连续单引号表示。实际值只填到服务器配置。

---

## 第 9 章 systemd 托管

```bash
sudo cp /tmp/blog.service /etc/systemd/system/blog.service
sudo systemctl daemon-reload
sudo systemctl enable --now blog
```

```bash
sudo journalctl -u blog -n 60 --no-pager
```

日志判读：

| 看到什么 | 说明 |
|---|---|
| `Tomcat started on port 9191` | 启动成功 |
| 配置文件不存在或不可读 | 核对 `--spring.config.location` 指定的路径和文件权限 |
| `Access denied for user` | 数据库账号或密码不对 |
| `Port 9191 was already in use` | 有残留进程，`ss -tlnp \| grep 9191` 找出来 |

unit 文件里几个不能动的项：

```ini
WorkingDirectory=/opt/myselfblog     # 外部 config/ 就靠它定位
Environment="TZ=Asia/Shanghai"       # 保证 LocalDateTime.now() 是北京时间
SuccessExitStatus=143                # SIGTERM 退出（128+15）不算失败
Restart=always                       # 崩溃自动拉起
```

`WorkingDirectory` 是进程的工作目录。生产配置通过绝对路径指定；应让 `blog` 用户能够读取配置、写入上传和日志目录。

---

## 第 10 章 nginx 反代

```bash
sudo cp /tmp/nginx.conf /etc/nginx/conf.d/myselfblog.conf
sudoedit /etc/nginx/conf.d/myselfblog.conf
sudo nginx -t && sudo systemctl reload nginx
```

将 `server_name` 改成你的域名或服务器 IP。如需接收未匹配的 Host，使用 `listen 80 default_server;` 并检查是否有其他相同端口的默认站点。公网使用前，请配置 HTTPS 并将 HTTP 重定向到 HTTPS。

`nginx -t` 必须输出 `syntax is ok` 和 `test is successful`，否则别 reload。

### 两个关键数字

**`client_max_body_size 6m`**：nginx 默认只有 **1MB**。不写这行，传一张 2MB 的封面就直接 413，而且请求根本到不了 Java——在应用里怎么查都查不出来。

**`location /images/` + `alias`**：图片由 nginx 直接读磁盘，不经过 JVM，省内存也省线程。

### 防火墙

按服务器已启用的防火墙选择一种方式。使用 UFW 时，可先通过 `sudo ufw status` 查看状态；若远程登录，不要在未允许 SSH 时直接启用防火墙。

```bash
sudo ufw allow 80/tcp
# 配置 HTTPS 后放行 443
sudo ufw allow 443/tcp
```

使用 firewalld 时：

```bash
sudo firewall-cmd --permanent --add-service=http
# 配置 HTTPS 后放行 443
sudo firewall-cmd --permanent --add-service=https
sudo firewall-cmd --reload
```

只放行 80 和将来的 443。**9191 和 3306 永远不要放行**，它们只监听 `127.0.0.1`。

---

> **现场 08｜怀疑防火墙，其实是最后一个嫌疑人**
>
> 浏览器访问超时，第一反应是"防火墙没放行"。查下来：
>
> ```
> $ firewall-cmd --list-services
> dhcpv6-client http ssh        ← http 早就在了
> ```
>
> 更早的证据其实已经出现：Windows 上 `curl` 访问同一个地址返回 **200**。curl 和浏览器走同一条 TCP 路径，防火墙若拦，curl 也会超时。
>
> 真正的差别在代理：`curl.exe` 只读 `HTTP_PROXY` 环境变量，浏览器读 Windows 的**系统代理**。开着 Clash 之类的工具时，`192.168.x.x` 被当成外网地址转给了代理，代理不知道怎么处理，于是一直等到超时。
>
> **验证**：
>
> ```powershell
> curl.exe --noproxy "*" -I http://主机IP/
> ```
>
> **修复**：在代理软件里把 `192.168.0.0/16`、`10.0.0.0/8`、`127.0.0.1` 加进直连列表。
>
> 教训：先用 `curl` 分离"网络层"和"应用层"，不要一上来就改防火墙规则。改完没效果，还会怀疑自己改错了。

---

## 第 11 章 验收

### 命令行

```bash
curl -I http://127.0.0.1:9191/            # 后端直连
curl -I http://主机IP/                     # 经 nginx

curl -s -w "\nHTTP_CODE=%{http_code}\n" "http://127.0.0.1:9191/blogconfig/get"
curl -s -w "\nHTTP_CODE=%{http_code}\n" "http://127.0.0.1:9191/essay/essays"

date
mysql -u bloguser -p -e "SELECT NOW();"   # 必须和 date 一致
```

接口返回 `{"success":true,...}` 且 `HTTP_CODE=200` 才算真的通了。只看首页 `curl -I` 返回 200 不够——那只是静态 HTML。

### 浏览器

1. 局域网可用服务器 IP 验收首页；公网请打开 HTTPS 域名，确认首页正常渲染。
2. 打开同一站点的 `/admin/index.html`，确认后台能登录。不要通过公网 HTTP 提交密码。
3. 后台上传封面 → `ls -l /opt/myselfblog/uploads/` 出现新文件，页面图片正常显示
4. 发一篇文章，发布时间是北京时间
5. 注册新账号，能收到验证码邮件

### 管理员

`usermessage.access` 是 `varchar(1)`，`'1'` 为管理员，注册默认 `'0'`。

```bash
mysql -u bloguser -p blogmessage -e "SELECT account, access FROM usermessage;"
```

没有任何 `access='1'` 的行时才需要提权（**迁移数据的话，原来的管理员会一起过来，不用重新设**）：

```sql
UPDATE usermessage SET access='1' WHERE account='你的账号';
```

---

> **现场 09｜首页弹「服务暂时繁忙，请检查后端和数据库后重试」**
>
> 这句话不是后端写的，是前端对返回 JSON 的 5xx 请求显示的兜底文案（[common.js](../src/main/resources/static/js/common.js#L124)）：
>
> ```js
> response.status >= 500
>   ? "服务暂时忙碌，请检查后端和数据库后重试。"
>   : result.message || "操作没有完成，请重试。"
> ```
>
> 能显示这句，说明**响应体是合法的 JSON `Result`**——如果是 nginx 连不上后端（502），前端会走另一句"博客服务暂时没有正确响应"。所以这句话本身就排除了网络问题。
>
> 顺着 500 查日志，拿到真正的原因：
>
> ```
> Caused by: java.sql.SQLException: Access denied for user 'bloguser'@'localhost'
> ```
>
> 教训：**前端文案是给用户看的，不是给排查用的。** 看到兜底提示，第一时间去抓它对应的状态码和日志，别基于文案猜原因。

---

> **现场 10｜404 其实是好消息**
>
> 测试接口时用了个猜测的路径 `/blogconfig`，返回 404。
>
> 但这恰恰证明链路是通的：请求到了 nginx → 转发到了 Spring → Spring 给了响应。**404 只代表路径不存在，不代表部署失败。**
>
> 真正需要担心的是另外两种：
>
> | 结果 | 含义 |
> |---|---|
> | 超时 | 网络层或防火墙，包没到 |
> | `Connection refused` | 包到了，但没人监听这个端口 |
> | **404** | **服务活着，只是路径不对** |
> | 500 | 服务活着，代码里抛了异常 |
>
> 正确的路径要从代码里找（`@RequestMapping` + `@GetMapping` 拼起来），别猜。

---

## 第 12 章 排错方法论

按这个顺序，从底层往上，每一步都能排除一整类问题：

```bash
# 1 服务活着吗
sudo systemctl status blog nginx --no-pager

# 2 端口在听吗，听在哪个地址
ss -tlnp | grep -E ':80|:9191'

# 3 本机能连吗
curl -I http://127.0.0.1/
curl -I http://127.0.0.1:9191/

# 4 外部能连吗
curl -I http://主机IP/

# 5 接口层能查库吗
curl -s -w "\nHTTP_CODE=%{http_code}\n" "http://127.0.0.1:9191/blogconfig/get"

# 6 最后才看日志
sudo journalctl -u blog -n 100 --no-pager | grep -E "ERROR|Caused by|Exception" | tail -20
```

`ss` 的输出要看清监听地址：

```
LISTEN 0 511           0.0.0.0:80        ← nginx，任何网卡可达
LISTEN 0 100  127.0.0.1:9191             ← 应用，只有本机能连，符合设计
```

如果 9191 那行显示 `0.0.0.0:9191`，说明 `server.address: 127.0.0.1` 没生效，配置没被加载。

### 三个判断原则

1. **能返回任何 HTTP 状态码，就说明链路通了。** 超时和 `refused` 才是网络层问题。
2. **日志里永远有 `Caused by`。** Spring 会把异常包装好几层，最底层那句才是真正原因，往上都是"因为...所以..."的转述。
3. **改完配置没生效，先查文件权限和加载顺序。** 大部分"改了没用"都不是内容写错，而是应用根本没读到。

---

## 第 13 章 日常运维

### 发版

```powershell
# 本地
.\mvnw.cmd -B clean verify
scp target/MyselfBlog-0.0.1-SNAPSHOT.jar 用户@主机IP:/tmp/app.jar

```

```bash
# 服务器
sudo systemctl stop blog
sudo cp /tmp/app.jar /opt/myselfblog/app.jar
sudo chown blog:blog /opt/myselfblog/app.jar
sudo systemctl start blog
```

| 文件 | 频率 |
|---|---|
| `app.jar` | **每次发版** |
| `config/application.yml` | 改密码、换邮箱时 |
| `blog.service`、`nginx.conf`、SQL 脚本 | 首次配置，一次性的 |

重启会让所有在线用户掉登录（Session 在内存里），发版前留意。

### 只有 jar 需要重传，配置不用重新打包

改 `/opt/myselfblog/config/application.yml` 后执行 `systemctl restart blog` 即可生效，**不需要重新构建**。这正是把配置外置的意义。

### 备份

```bash
# 用 Linux 的 Bash 执行
set -euo pipefail
umask 077
DAY=$(date +%F)
mkdir -p /opt/myselfblog/backups
mysqldump -u bloguser -p --no-tablespaces --default-character-set=utf8mb4 --single-transaction blogmessage \
  | gzip > /opt/myselfblog/backups/db-$DAY.sql.gz
tar czf /opt/myselfblog/backups/uploads-$DAY.tar.gz -C /opt/myselfblog uploads
find /opt/myselfblog/backups -type f -mtime +7 -delete
```

这里的 `-p` 会交互提示输入密码。需要定时备份时，请使用专用的 MySQL 客户端配置文件并将权限设为 `600`，不要把密码写在脚本或命令行里。定期把备份复制到另一台机器，并演练恢复。

### 日志

`logging.file.name: /var/log/myselfblog/app.log` 会持续增长。长期运行要么配 logrotate，要么去掉这行只依赖 journald（自带轮转和容量上限）。

### 已知限制

- **内存 Session**：重启掉登录，且无法多实例。个人博客可接受
- **单机单库**：应用和 MySQL 同机，机器挂了全挂
- **没有健康检查**：只能靠 `Restart=always` 和外部探测

---

## 附录 A 完整命令清单

从零到跑通，按顺序执行。

```bash
# ---------- 1. 环境 ----------
sudo apt update
sudo apt install -y openjdk-17-jdk-headless mysql-server nginx
ip -4 addr show | grep inet          # 记下 IP

# ---------- 2. 时区 ----------
sudo timedatectl set-timezone Asia/Shanghai
sudo systemctl restart mysql
date

# ---------- 3. 数据库 ----------
sudo mysql -u root -p
```

```sql
CREATE DATABASE blogmessage CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'bloguser'@'localhost' IDENTIFIED BY '替换为同一个强随机密码';
CREATE USER 'bloguser'@'127.0.0.1' IDENTIFIED BY '替换为同一个强随机密码';
GRANT ALL PRIVILEGES ON blogmessage.* TO 'bloguser'@'localhost';
GRANT ALL PRIVILEGES ON blogmessage.* TO 'bloguser'@'127.0.0.1';
FLUSH PRIVILEGES;
EXIT;
```

```bash
# ---------- 4. 目录与用户 ----------
sudo mkdir -p /opt/myselfblog/config /opt/myselfblog/uploads /var/log/myselfblog
sudo useradd --system --no-create-home --home-dir /opt/myselfblog --shell /usr/sbin/nologin blog
sudo chown -R blog:blog /opt/myselfblog /var/log/myselfblog

# ---------- 5. 放文件 ----------
sudo mv /tmp/app.jar         /opt/myselfblog/app.jar
sudo install -o blog -g blog -m 600 /tmp/application.yml /opt/myselfblog/config/application.yml
sudo chown blog:blog /opt/myselfblog/app.jar

# ---------- 6. 初始化数据 ----------
mysql -u bloguser -p --default-character-set=utf8mb4 blogmessage < /tmp/init-blog-config.sql
mysql -u bloguser -p blogmessage -e "show tables;"      # 应为 10 张

# ---------- 7. 改配置 ----------
sudo nano /opt/myselfblog/config/application.yml        # 填密码、邮箱、授权码
sudo chown blog:blog /opt/myselfblog/config/application.yml
sudo chmod 600 /opt/myselfblog/config/application.yml

# ---------- 8. systemd ----------
sudo cp /tmp/blog.service /etc/systemd/system/blog.service
sudo systemctl daemon-reload
sudo systemctl enable --now blog
sudo journalctl -u blog -n 60 --no-pager                # 找 Tomcat started

# ---------- 9. nginx ----------
sudo cp /tmp/nginx.conf /etc/nginx/conf.d/myselfblog.conf
sudoedit /etc/nginx/conf.d/myselfblog.conf
sudo nginx -t && sudo systemctl reload nginx

# ---------- 10. 验收 ----------
curl -s -w "\nHTTP_CODE=%{http_code}\n" "http://127.0.0.1:9191/blogconfig/get"
```

---

## 附录 B 踩坑速查

| # | 现象 | 真正原因 | 处理 |
|---|---|---|---|
| 01 | `hostname: command not found` | 精简镜像没装 | 用 `ip -4 addr show` |
| 02 | `sudo mysql` 报 `using password: NO` | root 是密码认证不是 socket | `sudo mysql -u root -p` |
| 03 | `Access denied for 'bloguser'@'localhost'` | 反向 DNS 把 127.0.0.1 解析成 localhost，账号不匹配 | 补建 `@'localhost'`；加 `-h` 无效 |
| 04 | 配置密码填成了 root 的 | 混淆两台机器的实例，且应用不用 root | 填 bloguser 的密码 |
| 05 | `scp: stat local ... No such file` | 路径里多打了个反斜杠 | 传完 `ls` 核对 |
| 06 | 迁移前没有可用的备份 | 未先核对备份 | 先检查备份并在空库演练导入 |
| 07 | 配置改对了但应用仍连不上 | `sudo sed -i` 让属主变 root，`blog` 读不到 | `chown blog:blog` + `chmod 600` |
| 08 | 浏览器超时，防火墙已放行 | 浏览器走系统代理，内网 IP 被转给代理 | `curl --noproxy` 验证，加内网直连规则 |
| 09 | 页面弹「服务暂时繁忙」 | 前端对 5xx 的兜底文案 | 抓状态码和 `Caused by`，别看文案猜 |
| 10 | 接口返回 404 | 路径猜错了 | 404 是链路通的证据，去代码里找真实路径 |
| 11 | 建表报 `Unknown collation` | MySQL < 8.0 或 MariaDB | 换 MySQL 8.0+ |
| 12 | 上传 413 | nginx `client_max_body_size` 默认 1MB | 设 6m |
| 13 | 大文件上传连接被重置 | Tomcat `maxSwallowSize` 默认 2MB | 已设 10MB |
| 14 | 时间差 8 小时 | 系统 UTC，JVM 与 MySQL 各取各的 | `timedatectl` + systemd `TZ` |
| 15 | 登录成功刷新即掉线 | `cookie.secure=true` 却走 HTTP | 改回 `false` 或上 HTTPS |
| 16 | 静态资源全 404 | 前端用 `/css/...` 绝对路径 | 只能部署在域名根路径 |

---

## 附录 C 最终状态

| 项 | 值 |
|---|---|
| 应用目录 | `/opt/myselfblog/`（`app.jar` + `config/application.yml` + `uploads/`） |
| 运行用户 | `blog`（系统用户，无登录 shell） |
| 监听 | nginx `0.0.0.0:80` → Spring `127.0.0.1:9191` |
| 数据库 | `blogmessage`，账号 `bloguser@localhost` + `bloguser@127.0.0.1` |
| 日志 | `journalctl -u blog` + `/var/log/myselfblog/app.log` |
| 上传 | `/opt/myselfblog/uploads/`，经 nginx `/images/` 直供 |
| 公网开放前 | 配置域名和 HTTPS；安排异地备份与日志轮转 |

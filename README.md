# xuanlike的个人博客学习

基于现有 Spring Boot 接口制作的蓝白简约风格博客。前端使用原生 HTML、CSS、JavaScript，无需安装 Node.js 或单独启动前端项目。

## 启动和查看

首次从 GitHub 克隆后，需要先创建本地配置文件（已有配置时保留原文件）：

```powershell
Copy-Item src/main/resources/application-example.yml src/main/resources/application.yml
$env:DB_PASSWORD = "你的本机数据库密码"
```

然后在同一个终端运行下方的 Maven 命令。使用 IDEA 启动时，可在 Run Configuration 的环境变量中设置 `DB_PASSWORD`。示例默认连接本机 `blogmessage` 数据库，账号为 `root`；也可以通过 `DB_USERNAME`、`DB_URL`、`BLOG_UPLOAD_DIR` 和 `PORT` 调整配置。

真实的 `application.yml`、上传目录、编译产物和 IDE 配置不进入版本库。GitHub 中保留 `application-example.yml`，不包含你的数据库密码。首次创建空数据库时，可在数据库工具中选择目标数据库后执行 [MySQL 初始化脚本](sql/init-blog-config.sql)；已有数据库应单独编写迁移脚本。`schema-test.sql` 仅用于自动化测试，不能当作生产建表脚本。

部署到 Linux 时，参见 [MySQL + systemd + nginx 部署教程](deploy/DEPLOY.md)。生产配置使用独立的 `deploy/config/application-example.yml` 模板，请在服务器上填写凭据，不要提交实际配置。

注册和重置密码使用邮箱验证码。需要发送邮件时，在环境变量中设置 `MAIL_HOST`、`MAIL_PORT`、`MAIL_USERNAME`、`MAIL_PASSWORD` 和 `MAIL_SSL_ENABLED`，对应邮箱服务商的 SMTP 配置。示例配置默认使用本机邮件服务；运行自动化测试无需配置真实邮箱。

1. 确认 MySQL 已启动，数据库连接与 `src/main/resources/application.yml` 保持一致。
2. 在 IDE 中运行 `MyselfBlogApplication`，或在项目根目录执行：

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

3. 正常博客地址：<http://localhost:9191/>。
4. 完整示例界面：<http://localhost:9191/?demo=1>。示例文章只用于预览，不会自动写入数据库；从提示条可返回真实博客。
5. 管理后台：<http://localhost:9191/admin/index.html>。后台复用登录 Session，仅管理员 `access = "1"` 可进入。

正常博客读取 MySQL 中的真实数据。数据库没有文章或分类时显示空状态，不会伪造真实文章。请通过 HTTP 地址查看页面，不要直接双击 `index.html`，否则相对路径和接口请求无法正常工作。

## 已有界面和功能

- 首页、分类页、时光归档、关于我，以及手机端布局。
- 文章搜索、分类筛选、分页、网格和列表视图。
- 文章详情、Markdown 基础排版、阅读次数、点赞与取消点赞、评论分页、复制文章链接。
- 注册、登录、退出，以及刷新后恢复 Session 登录态。
- 管理功能集中在独立后台：新建文章、文章编辑/删除/置顶、草稿保存/续写/发布/删除、封面上传、分类管理、按文章管理公开评论、按 ID 查询用户。

游客无需登录即可浏览前台。普通用户和管理员登录后都留在前台，管理员额外显示顶部“进入后台”按钮，点击后才进入后台。后台顶部的“查看博客”可以直接返回前台，前后台共享 Session，退出状态也会同步。后台编辑已发布文章通过 `GET /admin/essays/{id}` 读取完整正文。该接口只读：不写库、不增加阅读次数，匿名返回 401、普通用户返回 403、草稿或回收站文章返回 404。[后台接口对接清单](docs/backend-admin-contract.md) 保留了前端原有的对接规划；当前接口以 Java Controller 为准。

当前后端还提供文章标签、分类和标签组合筛选、文章下架、回收站恢复与彻底删除、评论审核及回复、邮箱验证码注册、修改和重置密码、博客配置及统计接口。这些能力是否已显示在页面上，取决于前端是否完成对应接口的对接。本次同步本地后端并完善测试，前端代码保持原样。

普通用户可以阅读、点赞和评论；写文章、管理草稿和上传图片沿用后端的管理员权限规则，即 `usermessage.access = '1'`。前端不会自动把新注册用户设为管理员。文章分类来自现有分类接口，编辑器也支持“暂不分类”。

封面上传支持 JPG / PNG，不超过 5 MB，图片宽高不超过 5000 像素。正文支持标题、加粗、列表、引用和代码块；原始 HTML 会转义成文字。

## 前端文件怎么找

| 文件 | 作用 | 常见修改场景 |
| --- | --- | --- |
| `src/main/resources/static/index.html` | 页面骨架、导航、首页介绍、侧边栏 | 修改博客名称、欢迎语、公告 |
| `src/main/resources/static/css/site.css` | 设计变量、布局、卡片、弹窗、响应式样式 | 修改主色、字号和手机端排版 |
| `src/main/resources/static/js/app.js` | 请求接口、页面路由、数据渲染、表单提交 | 对接新接口、修改示例文章、修改“关于我” |
| `src/main/resources/static/js/common.js` | 前后台共用的请求、转义、图标和 Markdown 工具 | 修改统一请求处理或正文排版 |
| `src/main/resources/static/admin/index.html` | 后台页面骨架、侧栏和登录区域 | 修改后台名称和导航 |
| `src/main/resources/static/css/console.css` | 后台工作台、表格、编辑器和手机布局 | 调整后台样式 |
| `src/main/resources/static/js/admin.js` | 后台全部管理操作，顶部集中定义 API 地址 | 对接后台接口 |
| `src/main/resources/static/assets/` | SVG 图标、头像和本地风景照片 | 替换封面或头像 |

CSS 顶部 `:root` 中集中定义了设计变量，例如 `--text`、`--border`、`--accent`。调整配色时只改这些变量即可。

## 一个请求怎样变成页面

以文章列表为例：

```text
浏览器打开首页
  → app.js 调用 fetch('/essay/essays?pageNum=1&pageSize=4')
  → EssayController 接收分页参数
  → EssayService / Mapper 查询数据库
  → 后端返回 { success, message, data }
  → app.js 用 data.records 渲染文章卡片
```

前端与后端由同一个 Spring Boot 项目提供，使用同源相对地址，无需配置跨域。登录后浏览器自动携带 Session Cookie；前端不保存密码。文章列表返回标题、分类、封面、摘要、阅读和点赞计数、发布时间及置顶状态，省略正文；详情接口返回正文、标签和当前用户的点赞状态。`GET /user/me` 用来恢复登录态。用户和文章的自增主键采用 `Long`，新对象的 ID 为 `null`，由数据库生成。

## 图片来源

两张风景照片均已保存到本地，打开博客时无需访问图片站点：

- `green-hills.jpg`：[Shibin Joseph / Unsplash](https://unsplash.com/photos/rolling-green-hills-under-a-bright-blue-sky-KvlCSWbsiR0)。
- `quiet-lake.jpg`：[Cătălin Todosia / Pexels](https://www.pexels.com/photo/lush-green-mountain-by-tranquil-lake-36856732/)。

其他插图为项目内的 SVG 矢量素材。

## 验证说明

需要 JDK 17。在项目根目录运行全部测试并打包：

```powershell
.\mvnw.cmd -B clean verify
```

测试已适配当前五参数的 `getAllEssay(pageNum, pageSize, keyword, categoryId, tagId)` 和文章详情接口，当前共 135 个测试。Spring 上下文和 H2 用例在 Maven 下可直接运行；Mockito 单元测试需要 JVM 允许动态附加 agent，若 Maven 报 `Could not initialize plugin: interface org.mockito.plugins.MockMaker`，可先在 IDE 中运行这类用例。

| 测试范围 | 验证内容 |
| --- | --- |
| Controller | 请求参数绑定、分页默认值、登录拦截、业务状态码、错误 JSON 和数据库异常响应 |
| 后台编辑详情 | 管理员读取已发布文章完整正文，匿名、普通用户和草稿/回收站的状态码，读取不增加阅读次数 |
| 文章校验 | 标题、摘要、封面长度边界，分类、标签和分页参数，发布失败处理 |
| 查询与分页 | 分类、标签和关键词组合筛选，置顶/发布时间/ID 排序，末页、空页、每页 1 与 50 条 |
| 文章与草稿 | 自增主键、发布、编辑、下架、草稿保存和发布、回收站恢复、关联数据清理 |
| 阅读、标签与点赞 | 阅读计数、草稿访问权限、标签去重和清空、重复点赞、取消点赞幂等及用户隔离 |
| 事务 | 标签写入失败时回滚新文章，替换标签失败时恢复原有关联 |
| 用户 | BCrypt 密码校验和散列保存、注册验证码拦截、重复注册、UTF-8 密码长度及年龄边界 |
| 上传 | 权限、真实图片格式、随机文件名、大小与尺寸限制、损坏图片和存储失败 |

测试通过 `test` 配置使用 H2 内存数据库和临时上传目录；用户单元测试模拟验证码服务，不发送真实邮件。另已在不加载本地 `application.yml` 的情况下完成全量测试和打包。H2 用于验证业务与 SQL 基本行为，不能替代真实 MySQL 的兼容性和并发验证。评论审核、博客配置、统计和邮件投递尚未完整覆盖，现有前端与这些新增后端接口的浏览器联调也不属于本次验证范围。

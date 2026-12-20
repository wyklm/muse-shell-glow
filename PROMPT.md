# 一键复刻提示词 / One-Shot Replication Prompt

> 用法：把下面整段提示词复制到你自己的 Muse 里发送，Muse 会带你一步步做完。
> Usage: copy the whole prompt below into your own Muse and send it; Muse will walk you through every step.

---

## 中文提示词（复制下面整段）

```text
我想让你控制我的安卓手机，复刻这套方案：https://github.com/wyklm/muse-shell-glow
（绿色光晕版 Muse Shell，基于 catbreast/muse-android-shell，MIT 开源）

请按下面步骤做，每步做完报告进度，卡住直说卡在哪：

1. 安装技能：把 muse-android-shell 做成技能装到你的自定义技能目录
   （写 SKILL.md，说明：需要 Shizuku 或 root、装 APK、授权、连中继；
   支付/验证码/银行不自动操作）。

2. 编译 APK：克隆上面的仓库，用 JDK 17 + Android SDK build-tools
   跑 ./app/build.sh 编译 MuseShell.apk，验证签名后发给我安装。
   每次改代码要升版本号（versionName + versionCode），否则手机可能装不上新版。

3. 我安装后会授权：Shizuku、辅助功能（无障碍）、所有文件访问、
   悬浮窗、忽略电池优化。授权完我告诉你。

4. 起中继：服务端跑 server/server.py（只绑 127.0.0.1:8390），
   生成两把随机令牌（手机令牌 + 管理令牌）存好，不要把管理令牌发出来。
   用 Pinggy 免费隧道把 8390 暴露成 https 地址（约 60 分钟过期，
   地址变了要重新给我）。把服务地址和手机令牌发给我，
   我填进手机壳控制台，保存配对并启动服务。

5. 验证连接：查中继 status 确认手机在线，调 a11y.status 和
   privilege.status 确认无障碍开启、Shizuku 已授权。

6. 操作规矩（写进你的长期记忆）：
   - 每次操作我手机前，先用 notify 工具在手机上发通知，
     标题「诺诺正在操作手机」，说明正在做什么。
   - 操作时屏幕四边亮绿色羽化光晕跑马灯（本仓库已实现，
     全屏绕一周含状态栏，操作结束 6 秒熄灭），让我知道你在操作。
   - 蓝色 M 悬浮球隐藏不显示，避免和聊天图标混淆。
   - 操作目标应用前，先把聊天小窗点最小化（左上角减号），
     再打开目标应用操作；需要和我对话时，回桌面点 Muse
     聊天图标（蓝色 m）恢复，不要点手机壳的图标。
   - 支付、验证码、银行不自动操作；删文件、装卸应用、
     改系统设置等敏感操作先经我确认。

7. 测试：最小化聊天窗，打开抖音刷 3 条（坐标上滑），
   再回桌面点 Muse 图标恢复聊天，告诉我刷到了什么、
   光晕亮没亮。

全程短句、列表、说重点。英文词带中文解释。
```

---

## English Prompt (copy the whole block below)

```text
I want you to control my Android phone by replicating this setup:
https://github.com/wyklm/muse-shell-glow
(Muse Shell Green Glow Edition, based on catbreast/muse-android-shell, MIT)

Follow these steps, report progress after each one, and say plainly
where you get stuck:

1. Install the skill: create a muse-android-shell skill in your
   custom-skills directory (write a SKILL.md explaining: needs
   Shizuku or root, install the APK, grant permissions, connect
   the relay; never automate payments / verification codes / banking).

2. Build the APK: clone the repo above, run ./app/build.sh with
   JDK 17 + Android SDK build-tools to build MuseShell.apk,
   verify the signature, and send it to me to install.
   Bump the version (versionName + versionCode) on every code
   change, or the phone may refuse to install the new build.

3. After installing, I will grant: Shizuku, Accessibility,
   All-files access, Draw-over-other-apps, and ignore battery
   optimization. I will tell you when done.

4. Start the relay: run server/server.py (binds 127.0.0.1:8390 only),
   generate two random tokens (phone token + admin token) and store
   them safely; never send me the admin token. Expose port 8390 as
   an https URL via a free Pinggy tunnel (expires in ~60 minutes;
   send me the new address if it changes). Send me the service URL
   and the phone token; I will enter them in the shell console,
   save pairing, and start the service.

5. Verify the connection: check relay status to confirm the phone
   is online; call a11y.status and privilege.status to confirm
   Accessibility is on and Shizuku is authorized.

6. Operating rules (save these to your long-term memory):
   - Before every phone operation, send a phone notification with
     the notify tool saying what you are about to do.
   - While operating, a green feathered glow marquee lights up all
     four screen edges (implemented in this repo; wraps the full
     screen including the status bar, fades 6 seconds after the
     operation ends) so I know you are operating my phone.
   - The blue "M" floating ball stays hidden to avoid confusion
     with the chat app icon.
   - Before operating a target app, minimize the chat mini-window
     (the minus button at its top-left), then open the target app;
     when you need to talk to me, go to the home screen and tap
     the Muse chat icon (blue "m") to restore — not the shell icon.
   - Never automate payments, verification codes, or banking;
     confirm with me first before sensitive actions such as
     deleting files, installing/uninstalling apps, or changing
     system settings.

7. Test: minimize the chat window, open Douyin/TikTok and swipe
   through 3 videos, then return to the home screen, tap the Muse
   icon to restore chat, and tell me what you saw and whether the
   glow lit up.

Keep replies short, list-based, and to the point.
```

---

## 说明 / Notes

- 提示词里不含任何真实令牌或隧道地址，每个人复刻时由自己的 Muse 现场生成。
  The prompt contains no real tokens or tunnel addresses; each person's Muse generates its own during setup.
- Pinggy 免费隧道约 60 分钟过期、地址会变；长期用建议换固定域名隧道或 Cloudflare Worker 中继（仓库 `server/worker.js`）。
  The free Pinggy tunnel expires in ~60 minutes and its address changes; for long-term use, switch to a fixed-domain tunnel or the Cloudflare Worker relay (`server/worker.js` in this repo).

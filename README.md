# damn-clock-in

**永不迟到 · 我的打卡时间我做主**

BOE 移动门户的本地 Android 环境和独立的考勤辅助 App。**上下班计划固定定位打卡，
不设独立的自动定位开关；核验成功后退出 BOE 前台并锁屏息屏**。计划首次默认关闭。
BOE APK 由用户本地提供，不提交到 Git。

## 页面测试 App

应用名称为“永不迟到”；图标采用手握三叉戟、带坏笑的抽象几何恶魔，
使用珊瑚红、金色与深青色，并适配 Android 圆形及圆角方形启动器图标。

源码在 [app/](app/)，包名 `com.luskyle.clockintest`，支持 Android 10+，
不需要 root，也不需要真机长期连接电脑。

- 立即打卡 · 只到打卡页面：需要时自动登录，打开 BOE → 工作台 → 考勤打卡，识别目标页后停止，不提交考勤。
- 立即打卡 · 执行一次真实打卡：确认时段后执行一轮真实请求；已移除重复的预检和关闭全部计划按钮。
- 点击首页“永不迟到”标题可查看当前版本、检查 GitHub 更新并下载。
  更新包需与当前安装签名一致；由 Android 系统确认覆盖安装。
  只有上传了专用更新包的版本才可在线安装，详见[交付说明](docs/RELEASE.md)。
- 打卡方式固定为定位，不提供方式选择或独立提交开关；开启计划即定位打卡，手动打卡仍需确认。
- v0.9.8 兼容 BOE 4.1.7：仅将自身可点击的“定位打卡”计为按钮，排除记录中的同名文字；
  同一记录行拆开的时间和方式合并核验，仍排除旧记录、错误方式及超时记录。
  适配华为应用信息页的强行停止控件及确认文案，仍须核验包的 stopped 状态。
- v0.9.9 将华为强行停止控件及新增确认文案限定于系统厂商为 HUAWEI 的设备；
  其他厂商及未知设备继续使用原控件和确认规则。考勤核验仍兼容原合并格式与新拆分格式。
- v0.8.6 核验实际打卡成功后通过系统应用详情强行停止 BOE，再返回桌面并锁屏息屏，不清除登录数据。
  会停止 BOE 后台服务及消息直到下次打开；系统控件不可识别时明确告警，不误报进程已退出。
  仅导航、预检、失败及待核验不会触发成功收尾。
- 手动“立即打卡”不限当天发起次数；已成功、待核验或此前重试用完，也可再次确认新请求。
- 每轮独立持久化点击数，最多自动点击三次；每次先等十秒核验，可返回重进一次，成功即停。
  v0.9.7 自动任务先完成本轮最多三次定位点击，每次等待十秒核验，第二次后可返回重进一次；
  三次仍未成功或本轮超时/导航临时失败，隔 30 秒强行停止 BOE，确认 stopped 后再打开重试。
  从计划启动点起最多重试 30 分钟；强行停止失败、权限/认证阻断或本人接管时停止。
  窗口末尾不再直接中断已启动任务的核验。保留原请求时间和页面基线，先查新增记录再点击。
  在助手中主动操作可接管自动任务，后续计划不变；不另设“停止本次、保留计划”按钮。
  手动请求仍为单轮，重复请求可能生成多条真实记录，请先核验。
  重启不保证消除每次启动都会出现的更新弹窗；此类弹窗仍可能需要本人更新或关闭。
- 打开页面不点击提交、不修改计划。当天尚未尝试、仍有可用窗口时当天生效，窗口内只随机剩余整秒。
- 点击后核验 BOE 新增的对应方式、时间范围内记录；没有明确反馈就提示人工核验。
- v0.5.1 真机已完成同日再次手动定位、有限重试、新增记录核验、退出 BOE 前台和息屏的完整链路；
  原先成功和重试用尽不再拦截新请求。定时自动提交链路仍待实际验收。
- 上下班双卡片：分别设置时间段和开关，iOS 风格小时/分钟滚轮，24 小时制。
- 默认上班 07:40–07:45、下班 17:30–17:32，均可修改；两个计划默认关闭。
  已保存的自定义时间不因升级覆盖；上下班卡片不显示最近请求摘要，执行记录日志仍保留。
- 仅中国大陆工作日执行：跳过普通周末和法定假期，调休补班执行；两个时段独立随机测试。
- 已内置国务院公布的 2026 年日历，离线可用；未接入年份暂停并提示更新，不猜测工作日。
- 支持通知、权限检查、计划恢复、重复保护和本地记录。
- 也支持不需要发件邮箱的 [Bark iPhone 推送](docs/bark-notifications.md)：
  只填写 Key 即可测试，内置官方服务器，密钥加密保存，失败后保留队列并重试。
- 可在运行设置配置 [BOE 帐号与自动重新登录](docs/boe-auto-login.md)：
  本机加密保存，真实打卡及重试或本人主动测试、预检时可恢复登录；
  可能使 iPhone 上的 BOE 退出，验证码、人脸或密码错误仍需手动处理。
  只到打卡页面及主动息屏测试需要登录时会填帐号密码，但不提交考勤。
  空闲及非主动导航不登录，允许另一台手机挤掉安卓登录。
  明确密码错误和额外验证停止自动重试，须本人处理。
- 定时短时唤醒屏幕，无需助手首页在前台；无密码锁屏可请求系统解除，安全锁屏只提醒手动解锁。
- 运行设置提供“两分钟后息屏测试”；只执行一次，不修改上下班计划或当天次数。
- 不绕过安全锁屏、不伪造定位、不自动批准系统权限；未配置 BOE 凭据或需要额外认证时停止。
  强行停止、关机和厂商限制无法保证执行。

```bash
# 使用已有 Java 17 / Gradle 8.9 / SDK 34，离线运行单元测试、lint、构建
bash scripts/build-android.sh

# 在本项目模拟器中安装并打开面板；不会因此启动导航或定时
bash scripts/android.sh helper-install
bash scripts/android.sh helper-open
```

构建 APK：`app/build/outputs/apk/debug/app-debug.apk`。
真机安装步骤、授权说明、测试边界见 [测试助手说明](docs/android-helper.md)。
定时、后台唤醒、无障碍三态、一加后台保护及可靠性边界详见
[后台唤醒与无障碍实现机制](docs/background-accessibility.md)。

## CI/CD 与交付

GitHub Actions 在 PR 和 main 提交上运行单元测试、lint 及 APK 构建；
`v*` 标签通过版本校验后自动发布测试预发布，附测试 APK、未签名 release APK、
安装说明及 SHA-256 校验文件。详见[交付说明](docs/RELEASE.md)。
CI 测试 APK 使用临时签名，不能保证覆盖现有手机版本；不包含生产签名私钥。

## 已验证的运行方案

- 应用：`BOEYiDongMenHu.apk`，BOE移动门户 4.1.1，包名 `com.mobile.boe`，仅含 ARM64 原生库。
- 独立窗口：Android Emulator **36.1.9**，Google APIs Android 15 / API 35 x86_64 镜像，使用系统内置的 `libndk_translation.so` 运行 ARM64 代码。
- 专用 AVD：`DamnClockIn_Google_API35`。与 desktop-robot 的 AVD 分离，不修改其应用、Kiosk 配置或数据。
- 图形参数：`swiftshader_indirect`，关闭 Vulkan。当前主机上的 Emulator 37.2.12 + host 图形启动时挂起并崩溃，因此使用已实测成功的上述组合。
- 2026-10-29 实测：BOE 安装运行成功；用户登录后，测试助手已验证从工作台进入考勤页面并停止，未提交打卡。

此前 Cuttlefish 虽然允许安装，但缺少 ARM 转译，启动时出现
`EM_AARCH64 instead of EM_X86_64`。本项目的 `damn_clock_in` Cuttlefish 组已停止；
不要用它替代上述 Google APIs AVD。

## 使用

所有命令从本项目根目录执行，入口为 [scripts/android.sh](scripts/android.sh)。

```bash
# 首次创建；若已存在则保留数据，不重复创建
bash scripts/android.sh init

# 在独立终端中运行，保持该终端打开；出现安卓桌面后继续下面的命令
bash scripts/android.sh start
```

另开终端：

```bash
bash scripts/android.sh install
bash scripts/android.sh launch
bash scripts/android.sh status

# 不再使用时关闭本项目模拟器，保留数据
bash scripts/android.sh stop
```

脚本按 AVD 名查找设备，不假设固定的 `emulator-5554`，不操作其他项目实例。
`install` 使用 `adb install -r` 保留应用数据；`launch` 唤醒屏幕、启动应用，
并在五秒后检查进程。不会自动登录、同意协议或授予权限。
启动不加载旧快照，不擦除 userdata；请正常关闭模拟器，避免强杀进程。

## 外置资源

大型镜像、SDK、AVD 和用户数据仍放在 `/media/luskyle/DATA/android-lab`，不复制进仓库。
脚本不会下载或安装工具，默认使用现有资源：

| 资源 | 相对 android-lab 的位置 |
| --- | --- |
| Android SDK | `voice/tools/android-sdk` |
| Emulator 36.1.9 | `voice/tools/emulator-audio-36.1.9/emulator/emulator` |
| Java 17（创建 AVD 使用） | `voice/tools/amazon-corretto-17.0.20.12.1-linux-x64` |
| 系统镜像 | `voice/tools/android-sdk/system-images/android-35/google_apis/x86_64` |
| 项目 AVD 数据 | `DamnClockIn_Google_API35.avd` |

支持 `ANDROID_LAB_ROOT`、`ANDROID_SDK_ROOT`、`ANDROID_EMULATOR_BIN`、
`ANDROID_AVD_NAME`、`ANDROID_AVD_PATH`、`JAVA_HOME` 和 `BOE_APK` 环境变量；
详见 `bash scripts/android.sh help`。更换工具或镜像后须重新验证 ARM 转译与应用启动，
不能仅凭安装成功判断可运行。

## 排查

先运行 `status` 获取实际设备序列号，再使用同一 SDK 的 adb，避免不同 adb
版本交替使用导致服务重启：

```bash
ADB=/media/luskyle/DATA/android-lab/voice/tools/android-sdk/platform-tools/adb
SERIAL=emulator-5554 # 替换为 status 输出
"$ADB" -s "$SERIAL" logcat -b crash -d
"$ADB" -s "$SERIAL" shell getprop ro.dalvik.vm.native.bridge
"$ADB" -s "$SERIAL" shell pidof com.mobile.boe
```

预期 native bridge 为 `libndk_translation.so`。脚本清除启动进程继承的
`LD_LIBRARY_PATH` 和 `QT_IM_MODULE`，避免宿主 ROS/Flutter 库干扰模拟器的 Qt/图形加载。

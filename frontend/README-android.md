# ExpiryMate Android（Capacitor）

## 开启临期通知

1. 启动新版后端，确认已应用 Flyway V6。手机应能访问构建时配置的 API 地址。
2. 登录 App，点右上角齿轮。开启“开启临期提醒”，选择提前天数和每日检查时间，点“保存设置”。
3. 在“本机通知”中点“开启手机通知”，按系统提示授权。若系统已拦截，点“系统通知设置”，同时检查应用总开关和“临期提醒”渠道。
4. 点“发送测试通知”，从通知栏点开即可查看“今日提醒”。这个按钮检查本机显示和跳转，不会占用当天的正式提醒次数，也无法验证后台定时送达或云推送。

**每日提醒规则**

- 以手机时区和物品的有效到期日计算。提前天数选 3、1、0 时，只在还剩 3 天、1 天和到期当天提醒。所有清单的有效记录合并，每个账号在这台手机上每天最多一条。件数按记录统计，同一记录的库存数量不会放大件数。
- 无匹配物品时不发通知。已用完、已处理、已丢弃、已删除和已过期的物品不计入当天汇总。仍可在应用内查看过期物品。
- 本机到点时重新读取件数。离线时使用上次同步的计划，其他成员刚做的修改可能暂时没有反映。切回 App 或点“同步提醒”可刷新。详情仅在登录后联网读取。打开某条提醒会切换到所属清单并按名称查找。
- 手机重启、系统时间或时区变化后会重新安排检查。正常退出界面后仍可提醒。Android 省电策略可能推迟提醒，强行停止应用后应重新打开。若当天已经过了设定时间且有匹配项，同步后可补发一次。详见 [Android 定时任务说明](https://developer.android.com/develop/background-work/services/alarms)。
- “关闭本机通知”只解绑当前手机。退出登录会移除本机任务和已显示的通知。账号提醒总开关适用于所有设备，其他离线设备在下次成功同步后生效。

## 连接后端并构建

在 `frontend` 目录执行。真机调试时，先把下面的示例 IP 换成电脑当前的局域网地址。手机和电脑应在能互访的网络，后端需监听手机可以访问的端口。仅在可信开发网络中使用 HTTP。

```powershell
$env:VITE_API_BASE_URL = 'http://192.168.1.20:8080'
npm.cmd run android:apk
```

生成文件为 `android/app/build/outputs/apk/debug/app-debug.apk`。地址会同时写入页面资源和本机提醒配置。调试包仅对构建时指定的 API 主机放开 HTTP，局域网地址变化后需要重新构建。发布时使用设备可访问的 HTTPS 地址。Android 通过 Capacitor 原生 HTTP 共享登录会话。

也可用 Android Studio 运行。在 `frontend` 目录设置好地址后执行以下命令，再选择设备并运行 `app`。

```powershell
npm.cmd run android:sync
npm.cmd run android:open
```

## 可选的云推送

本地定时提醒无需 Firebase。支持 Google Play 服务且可连接 Firebase 的设备可再启用 FCM，手机按同一账号和日期去重。

1. 按 [Firebase Android 接入指南](https://firebase.google.com/docs/cloud-messaging/android/get-started) 注册包名 `com.expirymate.app`，把客户端配置放到 `frontend/android/app/google-services.json`，重新构建并安装。该文件已被 Git 忽略。
2. 按 [后端说明](../backend/README.md#可选的-firebase-云推送) 设置同项目的服务器凭据和 `FCM_PROJECT_ID`。服务账号密钥只留在服务器。
3. 开启手机通知，等待令牌注册完成后点“同步提醒”。显示“本地提醒和云推送”表示已登记令牌且后端设置了项目 ID。实际云端送达还取决于凭据权限、网络和手机系统。

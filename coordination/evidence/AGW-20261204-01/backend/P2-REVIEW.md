# AGW P2 独立差量审查

**FAIL：3项P2阻断。** 候选 `a073cdfb9aa888d1f46af2207d2e788c4f17dda1`，差量基线 `044220c30b6022a24759e382c979e5246f4a47a6`；仅8个客户端文件，本人非作者、产品只读。

## AGW-P2-B1 / P2

`apps/passenger-android/app/src/main/java/cn/hbzjhs/passenger/AppUpdater.kt:248–256`

Manual update event is consumed by initialization when prompt is temporarily unmounted

lastManual initializes to PassengerUpdateRequests.serial; manual effect only checks when manual != lastManual. MainActivity.kt371-373 conditionally unmounts prompt while busy/settings/city/detail. ProfileScreens.kt216-223 can increment serial without checking busy. A request raised while prompt is absent becomes lastManual on remount, so manual handling/status is skipped. Automatic startup fetch does not substitute for manual error/status handling.

最小修复：Keep an unconsumed/handled serial outside the conditional composition, or host the request consumer persistently and gate only prompting/install. Do not initialize handled serial to the newest requested serial.

## AGW-P2-B2 / P2

`apps/passenger-android/app/src/main/java/cn/hbzjhs/passenger/AppUpdater.kt:251–270`

Withdrawn/no-new-version manifest does not clear an old release and can lose to startup request

Success(null) changes only the status text, retaining release/downloadedApk. Startup LaunchedEffect(Unit) and manual LaunchedEffect(manual) can overlap with no shared request epoch. Reachable ordering: startup request returns old release while manual request is in flight, then manual returns withdrawn {} or no-new-version; UI status says latest but old release remains promptable/installable. An older startup response can also overwrite a newer manual result.

最小修复：Apply all fetch results through a latest-request gate. Successful null must clear release, cached APK reference, permission/error/prompt state and invalidate in-flight old-release download results.

## AGW-P2-B3 / P2

`apps/passenger-android/app/src/main/java/cn/hbzjhs/passenger/AppUpdater.kt:261–266`

Same-version replacement retains an APK from the previous manifest identity

Manual success clears downloadedApk only when versionCode changes. Downloaded package A (e.g. downloaded before granting unknown-source permission), dismissed prompt, and new manifest B with same versionCode but changed SHA256/bytes leaves A referenced. The new B prompt then uses ready file A via onConfirm297-301 without current-manifest hash/length revalidation. In-flight A download completion310-312 is likewise not bound to a release identity.

最小修复：Compare full artifact identity (versionCode, SHA256, bytes, role/path); on identity change invalidate ready file and old download results. Install only a file verified against the current release identity.

## 核验及边界

开始核验时HEAD匹配a073cdf且干净，diff --check PASS。写报告期间协调者继续改动并提交，最终只读快照HEAD已为3a0ce8240f140253d2b45e460a9aff5b419e12e4且干净；本报告仅对应冻结a073cdf，不预判新提交。PIN区域及竞价会话修复区域与044220c逐文本相同，原B1/R2/R3修复保留。协调者报告旧候选native04..09已覆盖PIN闭环，本人本次未重跑或冒认这些原生验证。其余钱包、订单计数、剪贴板、费用与登录卡定向审阅无新增阻断。构建/JUnit/模拟器/云端均NOT_RUN。

本报告为静态控制流与可达事件序列分析，未声称已在设备上复现竞态。修复后需核验：组件离开/重入期间的手动事件、启动/手动错序响应、清单撤回、同版本不同SHA/长度替换，以及旧下载迟到完成。

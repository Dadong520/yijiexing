# AGW P2 修复最终独立复核

**PASS（限定源码差量）**，候选 `3a0ce8240f140253d2b45e460a9aff5b419e12e4`，基线 `a073cdfb9aa888d1f46af2207d2e788c4f17dda1`。修复作者coordinator；backend非作者独立裁定。

1. B1关闭：事件序号和handledSerial不依赖临时挂载；单一LaunchedEffect请求完整返回并处理后才确认，取消时保留pending。
2. B2关闭：启动/手动统一effect；合法无新版本赋值null，撤回/无效/网络失败清除旧release、ready、error及permission；先完整校验条目再判断新旧，不将空/坏清单说成最新。
3. B3关闭：使用完整AppUpdateRelease相等性比较，版本相同但SHA/bytes/URL变化也清下载引用；检查中禁止安装，旧下载成功回调只有当前目标仍匹配才设置ready或启动安装。

实际检查：冻结diff及关联控制流、单一effect/取消传播/安装门禁源码结构检查；diff --check PASS，HEAD精确匹配、工作区干净。仅AppUpdater.kt和AppUpdateRulesTest.kt两文件变化；司机CoreScreens及之前PIN/Bid修复区域无变。新增规则回归测试源码已检查，测试执行NOT_RUN（root负责）。

原P2-REVIEW.json/md保留a073cdf历史FAIL，不覆盖。当前无剩余源码阻断。原生最新/失败提示、旧30覆盖更新31、双端构建及最终发布回读由coordinator完成，本人未运行构建/模拟器/云端操作。

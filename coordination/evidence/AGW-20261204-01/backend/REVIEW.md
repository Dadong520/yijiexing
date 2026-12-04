# AGW 独立后端审查

结论 **FAIL / BLOCKING（1项P2）**。候选 `e1cbf8eac9248973f85fc5f6bb620694b6ade1b2`，基线 `5694746cbda2d80934bd3d5564a90363862a2e0e`。本人非作者；只读11个客户端文件与相关原有门禁，未改产品。

- **AGW-B1 / P2**：`candidates/driver-0.3.6-r2/android/app/src/main/java/cn/hbzjhs/driver/preview/CoreScreens.kt:1460–1493` 的 `BasicTextField.decorationBox` 仅绘制四个数字格，遗漏 `innerTextField()`。Android官方API明确要求调用恰好一次。请保留内部编辑控件，再定向复验焦点、输入、删除、错误重试与服务端校验上车。此为源码契约发现，未冒称已在模拟器复现失败或崩溃。
- **风险AGW-R2**：同文件1547–1567，竞价预估改为400ms debounce直接 LocalApi GET，保留整数分校验和取消传播，但绕过旧store.query的会话/epoch提交保护。建议显式绑定凭据及返回对应金额/订单；未复现跨账号泄漏，不列已证实P1。
- **文案AGW-R3**：1445声称输入后自动核验，实际仍须按钮确认。真实验证仍经最新ARRIVED检查及服务器phoneTail门禁。

倒计时未改期限锚点，支付冻结金额/版本校验及预约scheduledAt路径保留；两端更新器、CountdownPresentation、ConnectedStore及后端产品树与基线一致。更新器既有修复未见回退。

实际检查：逐diff/调用路径定向审查；冻结源码结构检查确认遗漏内部编辑控件；`git diff --check 5694746cbda2d80934bd3d5564a90363862a2e0e e1cbf8eac9248973f85fc5f6bb620694b6ade1b2` PASS；指定工作树HEAD与候选相同，工作区干净。Android构建/JUnit/模拟器/真机/发布均NOT_RUN。

官方依据：[BasicTextField API](https://developer.android.com/reference/kotlin/androidx/compose/foundation/text/BasicTextField.composable)。详细范围、风险、未运行项见同目录REVIEW.json。后续仅协调者安排修复、冻结新SHA、版本号和独立体验发布。

## 最终版本差量确认
最终集成候选 `4be11f9154f8e98f6746509ded76a9eaa26ecd47`，相对e1cbf8e仅两端build.gradle.kts版本：乘客31/1.1.29-experience、司机35/0.3.32-cloud。差量及diff --check PASS，未改包名/签名。AGW-B1源码未变，最终结论仍FAIL。

## 修复独立复核：044220c30b6022a24759e382c979e5246f4a47a6

**最终结论PASS（限定源码差量）**，修复作者coordinator，非作者backend独立裁定。相对4be11f9仅CoreScreens.kt，18插入/6删除，diff --check PASS、工作区干净。

- B1关闭：1463–1496命名并恰好调用一次innerTextField，matchParentSize叠放在数字格上，编辑文字透明；IME/焦点/语义内部编辑控件已挂载。
- R2关闭：1552–1580显式捕获credentials并作为effect键，开始清空旧估价，400ms后/响应后检查isCurrent，HTTP使用捕获凭据，错误提示同样校验会话，取消继续传播。
- R3关闭：1445改为输入后点击确认核验上车，符合现有手动提交。

版本仍乘客31/司机35；此前审阅的其他产品内容无额外改变。本人未重跑Android测试/构建/模拟器，原生焦点、输入、删除、错误重试及正确尾号上车由root实际补验；root报告的测试尚不冒认本人执行。原FAIL段为历史结论，以本节和REVIEW.json最新候选为准。

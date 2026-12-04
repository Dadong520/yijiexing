# 宜捷行协调短卡｜AGW 已发布完成

ACK 2026-10-26-v3；唯一协调/发布会话 01a241bd-8f33-7232-8d8a-65068321cdf5。旧协调者退休；context UNKNOWN，无可靠遥测。

- 用户本轮安排反重力优化并要求GitHub交付后验收发布；已确认仍发独立体验环境 yijiexing-driver-demo-1023/us-west1。
- 任务AGW-20261204-01；上游PR74 e1cbf8e后补P2 02bbda9。最终源码3a0ce8240f140253d2b45e460a9aff5b419e12e4；产品合并a94dde634d489ac1b1b0f24a273327e62b65c771。工作树/分支：/Users/dongge/.codex/tmp/yijiexing-ux-polish-20261205 / codex/ux-polish-acceptance-20261205，HEAD目前3a0ce824，产品干净。
- 双端95/164单测与正式体验构建、原签名、backend最终非作者复核和CI47374717145均PASS。root修复PIN编辑器、竞价会话绑定、乘客手动检查事件和旧安装引用；两轮FAIL历史已保留，最终P2-FINAL-REVIEW为PASS。
- 原生正式包隔离TLS验证双端30→31/34→35下载、授权和系统覆盖安装；PIN输入/删除/错误拒绝/正确上车、预约时间、返回、模拟支付、手动检查撤回恢复和夜间钱包通过。地图外网刻意受限，实机/OEM/实车导航NOT_RUN；支付模拟。
- 双包与清单已按generation切换，乘客1.1.29-experience（31）/司机0.3.32-cloud（35）；公网清单已核实。只写distribution对象，Cloud Run spec/revision/IAM保持。原测试生产未访问。
- 公网整包回读8da3451c-5972-4815-b66f-0f938128081a SUCCESS：乘客42707013字节、司机115553518字节，完整SHA256匹配清单；health/admin200，no-store清单。发布回执 evidence/AGW-20261204-01/RELEASE-RECEIPT.json。首次镜像问题和修正保留在readback-attempts.json。
- emulator-5580和自有TLS fixture已停，合成token/TLS私钥已删。无常驻服务；后台体验项目照常请求计费，不保活或暂停。
- 下一步：等待用户体验反馈；本卡、README和本批证据随检查点固化，合并信息从远端回读。不要重复发布或重跑已有效测试。backend空闲，下个大任务前复评；frontend下一大任务前更换建议保留。

- 本次待提交文件归root：README及获准中央协调快照；无未提交产品代码。当前HEAD3a0ce824为验收源码，之后检查点仅文档/证据变化。

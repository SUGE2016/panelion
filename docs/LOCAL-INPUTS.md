# 页面本地输入与无界面元件

页面内的简单联动使用接收元件的 `localInputs`。宿主将已声明事件的值传给同页元件的输入端口。需要组合状态时，可将无界面元件放入页面的后台槽位。业务操作仍通过元件发出的事件绑定到工作流。

## 配置

以一个 Select 和一个接收结果的 Select 为例。两个实例都放置完成后，使用已有的 `PUT /widgets` 保存接收方配置。将示例 ID 换成实际实例 ID 和所在槽位 ID。目录 ID 只在放置元件时使用。

```json
{
  "widgetId": "destination-instance",
  "panelId": "destination-panel",
  "index": 0,
  "data": {
    "localInputs": [
      {
        "source": "source-instance",
        "event": "change",
        "port": "in",
        "mode": "value",
        "replay": true
      }
    ]
  }
}
```

接收方沿用 `host.on({id, name: "in"}, handler)` 注册处理函数，卸载时使用 `host.off` 移除。宿主以页面 ID、来源实例和声明的事件匹配。一个输入端口只接受一个本地来源，同一来源可以有多个接收者。

| 模式 | 传入数据 | 晚挂载 |
|---|---|---|
| value | `{value: ...}`，优先使用事件载荷，否则读取来源在本次挂载中登记的值 | replay 默认为 false。显式设为 true 时，补发最后一次事件对应的 JSON 快照 |
| signal | `{}`，操作含义由接收端口决定 | 只投递当次事件，禁止回放 |

值处理函数应同步更新本地状态。同步赋值期间宿主阻止嵌套发出事件，避免联动回环。只使用可序列化的数据，图片等大对象通过标识或地址引用。功能只覆盖当前页面实例，卸载清除快照。事件传递不提供持久化和跨设备重放。

## 无界面元件

页面创建时已有 `extensions.isVirtual=true` 的后台槽位，运行时由 Preview 挂载。使用正常的元件包，声明输入和输出，按以下方式绑定。

1. 输入端口 `selection` 接收选择器的 change 值，`confirm` 接收按钮的 click 信号。信号配置使用 `{"source":"button-instance","event":"click","port":"confirm","mode":"signal"}`。
2. 在 selection 处理器中保存选择。在 confirm 处理器中校验状态，登记业务输入并发出元件自己声明的 `confirmed` 事件。只给 confirmed 配置业务工作流。处理回执时核对请求标识，处理中拒绝重复操作。
3. 回执、订阅、定时器与缓存随实例销毁。信号处理器需要显式管理异步重入、超时与幂等。运行时阻断同步回路，异步操作仍须由应用追踪。

## 发布和兼容

发布前校验同页来源、目录中的 emits 和 listens、端口唯一性、模式及回放选项。配置无效时保留上一个发布版本。清空本地绑定时提交空数组。

本地输入独立于既有的工作流绑定。如果同一来源另有工作流绑定，该工作流仍按原配置执行。不要为本地赋值注册名为 assign 的工作流。旧 Viewer 会忽略 localInputs，需先升级 Viewer，再发布依赖此功能的页面。旧页面和现有处理器名称保持兼容。

执行 `python scripts/test_authoring_flow.py` 验证发布、拒绝无效绑定和已发布版本读回。Viewer 的 `npm run test:unit` 覆盖值快照、信号、防回环、作用域、解绑和同 ID 重挂载。

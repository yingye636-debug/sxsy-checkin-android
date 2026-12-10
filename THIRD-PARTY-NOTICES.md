# Third-Party Notices

本项目的功能逻辑与工程形态参考了以下开源项目，特此说明。

## woziji1/shangxiang

- 项目地址：https://github.com/woziji1/shangxiang
- 用途：尚香书苑自动签到脚本（Python + GitHub Actions）
- 许可证：原仓库未附带许可证文件

本项目的签到、登录、积分查询、推广访问等业务流程来自对该脚本的移植：请求顺序、接口地址与参数规则与其保持一致，
对应的函数映射见 README 中的「与上游脚本的对应关系」。

本仓库的安卓端代码（Java + XML）为独立实现，未复制该项目的源代码。原仓库未声明许可证，其著作权仍归原作者所有；
若原作者对署名方式或授权范围有异议，请通过 Issue 联系，本项目会配合调整。

## Luckyboy-daidai/wb-checkin-android

- 项目地址：https://github.com/Luckyboy-daidai/wb-checkin-android
- 用途：WorkBuddy 每日签到的安卓客户端
- 许可证：MIT License
- 版权声明：Copyright (c) 2026 闪光男孩小志

本项目参考了该项目的工程结构与界面交互风格（原生 Java + XML + WorkManager 的技术选型、首页概览卡片 + 账号列表的布局思路），
安卓端代码为独立实现，未复制其源代码。依 MIT 许可证要求，其版权与许可声明保留如下：

```
MIT License

Copyright (c) 2026 闪光男孩小志

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## 依赖的开源库

本项目通过 Gradle 依赖以下开源库，源码不随本仓库分发，其许可信息随构建产物保留：

- AndroidX（AppCompat、RecyclerView、WorkManager、SwipeRefreshLayout）— Apache License 2.0
- Material Components for Android — Apache License 2.0

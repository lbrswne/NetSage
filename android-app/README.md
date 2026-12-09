# NetSage Android

- Package: `com.netsage.app`
- Stack: Kotlin, Jetpack Compose, coroutines, Gson
- Minimum SDK: 26
- Version: 0.3.0

主版本是本地优先应用，没有 Retrofit、OkHttp、账号系统或自建后端依赖。网络探测、射频空口采样、TCP 抖动统计、单连接耗时瀑布流与 TLS 证书链解析全部基于 Android/JDK 原生 API 在设备上执行；日志、规则和诊断会话保存在本机。

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

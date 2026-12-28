# Third-party software / 第三方软件

PlainSIP is AGPL-3.0-only. Use the matching Git tag for application source. Fetch SDK source, submodules, notices and scripts with the command below. No local SDK patches. See [AGPLv3](LICENSE), [GPLv3](licenses/GPL-3.0.txt) and [Apache 2.0](licenses/Apache-2.0.txt).

- Belledonne Communications, [Linphone SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52), commit 40a0da77344ad3a25e2d71dd72154239ba4cb4fe. The org.linphone.minimal Maven POM says GPLv3. The tag’s LICENSE.txt, liblinphone/LICENSE.txt and mediastreamer2/LICENSE.txt contain AGPLv3. Component terms apply individually. See also mswebrtc/COPYING and source headers (GPL-2.0-or-later wrapper), external/srtp/LICENSE (Cisco BSD), external/jsoncpp/LICENSE, and the notices in the source tree. The APK includes bctoolbox, jsoncpp, linphone, mediastreamer2, msaaudio, mswebrtc, ortp, srtp2 and the NDK C++ runtime (see [LLVM license](https://github.com/llvm/llvm-project/blob/main/libcxx/LICENSE.TXT) and NOTICE in NDK r27).
- Rebuild using the SDK README Android instructions, NDK r27 and the minimal-size options in .gitlab-ci-files/android/builds.yml (android-ninja-r27-minimal-size). For Git version metadata clone the upstream tag recursively. Run `git submodule status --recursive` to check the revisions pinned in the SDK tag. Build PlainSIP as in README.md, optionally pass -PlocalSdkAar=/absolute/path/to/rebuilt.aar to Gradle.
- [AndroidX](https://android.googlesource.com/platform/frameworks/support/), [Kotlin](https://github.com/JetBrains/kotlin), kotlinx.coroutines, JetBrains annotations, Guava listenablefuture and JSpecify use Apache 2.0. See [v1.4.1, v1.4.0, v1.3.1, v1.3.0, v1.2.1, v1.2.0, v1.1.2, v1.1.1, v1.1.0, v1.0.0, v0.9.0 and v0.8.0 dependencies](licenses/5.5.52/dependencies-0.8.0.txt), [v0.7.0 dependencies](licenses/5.5.52/dependencies-0.7.0.txt) or [v0.6.0 dependencies](licenses/5.5.52/dependencies.txt). For the current checkout run `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`. The Gradle wrapper is Apache 2.0 and retains its script notices.

发布说明链接至应用标签、上游 SDK 和仓库内的声明。按 SDK 自带说明和上述最小构建参数重建，应用构建见 README。各组件保留原作者版权及许可。

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```

[Notices and dependencies / 声明和版本清单](licenses/5.5.52/). Keep equivalent access to these sources available for as long as the binaries are offered. If upstream moves, replace the link with a working mirror.

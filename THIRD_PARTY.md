# Third-party software

- [Linphone SDK](https://gitlab.linphone.org/BC/public/linphone-sdk), Belledonne Communications. The build requests `org.linphone.minimal:linphone-sdk-android:5.5.52`. Its Maven metadata lists GPLv3. The [upstream licensing FAQ](https://www.linphone.org/en/faq/) identifies Liblinphone and Mediastreamer2 as AGPLv3. Check the license files of the exact upstream revisions for individual components.
- [AndroidX](https://android.googlesource.com/platform/frameworks/support/) Core and Media, and [Kotlin](https://github.com/JetBrains/kotlin), are build dependencies. Consult their release notices for bundled components.
- The [Gradle Wrapper](https://github.com/gradle/gradle) is distributed under the [Apache License 2.0](licenses/Apache-2.0.txt). Copyright notices are retained in the wrapper scripts.

Before distributing APKs, inventory the actual packaged dependencies, include their licenses and notices, and make the corresponding source available alongside the binaries. Include the matching application tag, native SDK sources with submodules, any patches, and build instructions. A Maven artifact alone does not provide source.

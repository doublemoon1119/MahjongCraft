package com.doublemoon1119.mahjongcraft.buildlogic.platform

import com.doublemoon1119.mahjongcraft.buildlogic.DETEKT_ALL_TASK_NAME
import com.doublemoon1119.mahjongcraft.buildlogic.isTargetModule
import org.gradle.api.Project
import org.gradle.language.base.plugins.LifecycleBasePlugin

/** 驗證所選 target 自己的模組的 root 任務名稱。 */
internal const val VERIFY_TARGET_MODULES_TASK_NAME: String = "verifyTargetModules"

/**
 * 在 root project 註冊 [VERIFY_TARGET_MODULES_TASK_NAME]，只對所選 target 自己的模組執行 `build` 與 `detektAll`。
 *
 * - 平台 target：target 與啟用的範例的模組，以及 root project 的 `build`。核心模組只編譯這些模組用得到的部分，它們自己的測試與檢查由
 *   `core` target 執行。
 * - `core`：每個模組，與直接執行 `build detektAll` 相同。
 */
internal fun Project.registerTargetModulesVerification() {
    tasks.register(VERIFY_TARGET_MODULES_TASK_NAME) {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Builds, tests and lints the modules of the selected target; for a platform target, without repeating the checks of the core modules."
        dependsOn(project.tasks.named { it == LifecycleBasePlugin.BUILD_TASK_NAME })
        if (project.isTargetModule()) dependsOn(project.tasks.named { it == DETEKT_ALL_TASK_NAME })
        project.subprojects.filter { it.isTargetModule() }.forEach { module ->
            dependsOn(module.tasks.named { it == LifecycleBasePlugin.BUILD_TASK_NAME || it == DETEKT_ALL_TASK_NAME })
        }
    }
}

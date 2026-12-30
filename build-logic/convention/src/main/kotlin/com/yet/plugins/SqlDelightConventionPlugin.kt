package com.yet.plugins

import app.cash.sqldelight.gradle.SqlDelightExtension
import com.yet.convention.library
import com.yet.convention.libs
import com.yet.convention.pluginId
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * `libs.plugins.local.sqlDelight`: SQLDelight for KMP modules (Android, iOS). Every database is generated with async
 * APIs, so a web worker driver (js/wasm) can be added later without touching the queries; Android and iOS use the
 * synchronous drivers through `Schema.synchronous()`.
 */
class SqlDelightConventionPlugin : Plugin<Project> {

    override fun apply(target: Project): Unit =
        with(target) {
            pluginManager.apply(libs.pluginId("sqlDelight"))

            extensions.configure<SqlDelightExtension> {
                // The only SQLite of the app is SQLCipher, which core:database brings (ADR-006). With the system
                // library linked too, the
                // order would decide, and a key could do nothing without an error.
                linkSqlite.set(false)
                databases.configureEach {
                    generateAsync.set(true)
                    // ADR-027 (amended 2026-12-11): every schema change is a numbered .sqm migration. The verify task
                    // checks that the migrations turn each kept databases/<version>.db into the current schema.
                    verifyMigrations.set(true)
                }
            }

            extensions.configure<KotlinMultiplatformExtension> {
                sourceSets.apply {
                    commonMain.dependencies {
                        implementation(libs.library("sqldelight-coroutines-extensions"))
                        implementation(libs.library("sqldelight-async-extensions"))
                    }
                    androidMain.dependencies {
                        implementation(libs.library("sqldelight-android"))
                    }
                    // Host (JVM) unit tests run against an in-memory JDBC SQLite driver.
                    getByName("androidHostTest").dependencies {
                        implementation(libs.library("sqldelight-driver"))
                    }
                    nativeMain.dependencies {
                        implementation(libs.library("sqldelight-native"))
                    }
                }
            }
        }
}

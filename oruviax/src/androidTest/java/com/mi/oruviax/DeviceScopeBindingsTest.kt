package com.mi.oruviax

import android.content.ComponentName
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.launcher.layout.LayoutSymbols
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.scopes.localUpdateTargets
import com.mi.oruviax.scopes.updaterBootloaderReportTarget
import com.mi.oruviax.scopes.updaterRequestTarget
import com.mi.oruviax.scopes.updaterRootTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.luckypray.dexkit.result.MethodData
import java.io.File

/** Read-only ABI fixtures for the PYB110 .301 applications. Never load or
 * execute the other apps' code in OruviaX, and never grant a module scope. */
@RunWith(AndroidJUnit4::class)
class DeviceScopeBindingsTest {
    private fun sample(pkg: String, version: String, verify: LayoutSymbols.() -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
        assumeTrue("$pkg $version fixture missing", info?.versionName == version)
        LayoutSymbols(context.classLoader, checkNotNull(info?.applicationInfo).sourceDir).use { it.verify() }
    }

    private fun LayoutSymbols.one(type: String, count: Int, vararg anchors: String): MethodData {
        val found = find(*anchors).filter { it.returnTypeName == type && it.paramCount == count }
        assertEquals(anchors.first(), 1, found.size)
        return found.single()
    }

    @Test fun frameworkCloneAndIdleContracts() {
        assumeTrue(Build.MODEL == "PYB110" && Build.DISPLAY.contains("17.0.2.301"))
        val loader = InstrumentationRegistry.getInstrumentation().targetContext.classLoader
        fun jar(name: String, verify: LayoutSymbols.() -> Unit) {
            val file = File("/system/framework/$name.jar")
            assertTrue(file.canRead())
            LayoutSymbols(loader, file.absolutePath).use { it.verify() }
        }
        fun LayoutSymbols.expect(owner: String, method: String, result: String, vararg params: String) {
            val matches = dex.findMethod {
                matcher { declaredClass = owner; name = method; returnType = result; paramTypes(params.toList()) }
            }
            assertEquals("$owner.$method", 1, matches.size)
        }
        jar("oplus-services") {
            val config = "com.android.server.am.OplusMultiAppConfigManager"
            expect(config, "getAllowedList", "java.util.List")
            expect(config, "getMaxCloneUserNum", "int")
            expect(config, "getMaxCreatedNum", "int")
            expect(config, "isAllowed", "boolean", "java.lang.String")
            expect("com.android.server.am.OplusMultiAppManagerService", "hasMaxCreatedNumLimitedFeature", "boolean")
            val data = "com.android.server.pm.OplusMultiAppDataManager"
            expect(data, "initMultiAppInfoList", "void")
            expect(data, "getBlackAppSnapshot", "java.util.Set")
            expect(data, "getMultiAppInfos", "java.util.List", "int")
        }
        jar("oplus-service-jobscheduler") {
            val helper = "com.android.server.OplusDeviceIdleHelper"
            for (method in listOf("getNewWhiteList", "getCustomizeWhiteList", "addNfcJapanFelica"))
                expect(helper, method, "void", "java.util.ArrayList")
            expect(helper, "reconfirmWhiteList", "void")
            expect(helper, "reconfirmWhiteAppSinceBoot", "void")
            expect(helper, "whiteListChangedHandle", "boolean", "java.util.ArrayList")
        }
        jar("services") {
            val owner = "com.android.server.DeviceIdleController"
            expect(owner, "addPowerSaveWhitelistAppsInternal", "int", "java.util.List")
            expect(owner, "removePowerSaveWhitelistAppInternal", "boolean", "java.lang.String")
            expect("com.android.server.wm.WindowState", "isSecureLocked", "boolean")
            expect(
                "com.android.server.wm.SensitiveContentPackages",
                "shouldBlockScreenCaptureForApp",
                "boolean",
                "java.lang.String",
                "int",
                "android.os.IBinder",
            )
            expect("com.android.server.wm.ActivityRecord", "setVisibility", "void", "boolean")
            expect("com.android.server.wm.ActivityRecord", "setVisibilityInner", "void", "boolean")
        }
        jar("oplus-services") {
            val ac = "com.android.server.wm.OplusAccessControlManagerService"
            expect(
                ac,
                "clearAccessControlPassPackages",
                "void",
                "com.android.server.wm.Task",
                "java.lang.String",
                "int",
                "java.lang.String",
                "com.android.server.wm.ActivityRecord",
            )
            expect(ac, "clearPassPackages", "void", "java.lang.String", "int")
            expect(ac, "isEncryptPass", "boolean", "java.lang.String", "int")
            expect(ac, "interceptResumeActivity", "boolean", "com.android.server.wm.ActivityRecord", "int")
            expect(ac, "addEncryptPass", "void", "java.lang.String", "int", "int")
            expect(ac, "removeAccessControlPassAsUser", "void", "java.lang.String", "int", "boolean")
            expect(ac, "changeUserState", "com.android.server.wm.OplusAccessControlManagerService\$UserState", "int")
            expect(ac, "getUserStateLocked", "com.android.server.wm.OplusAccessControlManagerService\$UserState", "int")
            assertTrue(
                dex.findMethod {
                    matcher {
                        declaredClass = "com.android.server.wm.OplusAppStartConfirmManager"
                        name = "checkMaliciousIntercept"
                        returnType = "android.util.Pair"
                    }
                }.isNotEmpty(),
            )
            expect("com.android.server.oplus.heimdall.service.RootService", "isRoot", "boolean", "java.lang.String")
            expect("com.android.server.oplus.heimdall.HeimdallService", "isRootEnable", "boolean")
            expect(
                "com.android.server.oplus.heimdall.root.RootDetector",
                "checkDeviceRootStatus",
                "void",
                "com.android.server.oplus.heimdall.root.ICheckRootCallback",
            )
            expect("com.android.server.oplus.heimdall.root.ICheckRootCallback", "notifyRootStatus", "void", "boolean")
            expect(
                "com.android.server.policy.StrategyActionButtonKeyLaunchApp",
                "actionInterceptKeyBeforeQueueing",
                "int",
                "android.view.KeyEvent",
                "int",
                "int",
                "boolean",
                "boolean",
            )
            expect(
                "com.android.server.policy.StrategyActionButtonKeyLaunchApp",
                "checkInterceptConditions",
                "java.lang.Integer",
                "boolean",
            )
            expect(
                "com.android.server.policy.StrategyActionButtonKeyLaunchApp",
                "injectActionButtonPressKeyEvent",
                "void",
                "android.view.KeyEvent",
            )
        }
        jar("telephony-common") {
            val sms = "com.android.internal.telephony.subscription.SubscriptionManagerService"
            for (name in listOf(
                "getActiveSubscriptionInfo",
                "getActiveSubscriptionInfoForSimSlotIndex",
                "getActiveSubscriptionInfoList",
                "getAllSubInfoList",
                "getAvailableSubscriptionInfoList",
            )) {
                assertTrue(
                    "$sms.$name",
                    dex.findMethod { matcher { declaredClass = sms; this.name = name } }.isNotEmpty(),
                )
            }
        }
    }

    @Test fun translation1742ContractsMatchBlacklistRestrictedAndBrowserGate() = sample(Hosts.Translation, "17.4.2") {
        one("boolean", 0, "Top Component Name is empty!", "isContainsInAppBlackList exception ")
        val guards = find("screen not support full")
        assertTrue(guards.isNotEmpty())
        val flagFields = guards.flatMap { it.usingFields }.map { it.field }.distinctBy { it.descriptor }.filter {
            it.className == "com.coloros.translate.screen.ScreenTranslationService" &&
                it.typeName == "java.util.concurrent.atomic.AtomicBoolean"
        }
        assertEquals(1, flagFields.size)
        val gate = one("void", 1, " not support browser translate, index:")
        val lock = gate.usingFields.map { it.field }.distinctBy { it.descriptor }.single {
            it.typeName == "java.util.concurrent.locks.ReentrantReadWriteLock"
        }
        val maps = gate.usingFields.map { it.field }.distinctBy { it.descriptor }.filter {
            it.className == lock.className && it.typeName == "java.util.LinkedHashMap"
        }
        assertEquals(2, maps.size)
        assertEquals(1, find("refresh browser white list config ").count { it.className == lock.className })
    }

    @Test fun game1133RootSafetyContractsMatch() = sample(Hosts.Game, "11.3.3") {
        one("android.os.Bundle", 0, "getSupportCoolEx bundle = ")
        assertEquals(
            1,
            dex.findMethod {
                matcher {
                    declaredClass = "com.platform.usercenter.tools.device.UCDeviceInfoUtil"
                    name = "isRoot"
                    returnType = "boolean"
                    paramCount = 0
                }
            }.size,
        )
        assertTrue(
            dex.findMethod {
                matcher { name = "safetyStatusChange"; returnType = "void"; paramTypes("java.lang.String", "int") }
            }.any { it.className.startsWith("business.module.gamefilter.") },
        )
    }

    @Test fun engineerAndSafeCenterAndSecurityPermissionAndTelephonyAndSystemUiContractsMatch() {
        sample(Hosts.Engineer, "17.0.0") {
            assertEquals(
                1,
                dex.findMethod {
                    matcher {
                        declaredClass = "com.oplus.engineermode.entrance.EngineerFragmentCompat"
                        name = "removeUnnecessaryPreference"
                        returnType = "void"
                        paramTypes("java.lang.String")
                    }
                }.size,
            )
            assertEquals(
                1,
                dex.findMethod {
                    matcher {
                        declaredClass = "com.oplus.engineermode.modeltest.ModelTestItemParser"
                        name = "checkFeatureSupport"
                        returnType = "boolean"
                    }
                }.size,
            )
            assertEquals(
                1,
                dex.findMethod {
                    matcher {
                        declaredClass = "com.oplus.engineermode.modeltest.ModelTestItemParser"
                        name = "parseModelTestItem"
                        returnType = "com.oplus.engineermode.modeltest.ModelTestItem"
                    }
                }.size,
            )
        }
        sample(Hosts.SafeCenter, "17.4.0") {
            assertTrue(find("key_app_lock_time").isNotEmpty())
            assertEquals(
                1,
                dex.findMethod {
                    matcher {
                        declaredClass = "com.coui.appcompat.preference.COUIMenuPreference"
                        name = "setEntryValues"
                        paramTypes("java.lang.CharSequence[]")
                    }
                }.size,
            )
        }
        sample(Hosts.Permission, "17.02.002") {
            assertEquals(
                1,
                dex.findMethod {
                    matcher {
                        declaredClass = "com.oplusos.securitypermission.permission.PermissionGroupsActivity"
                        name = "onCreate"
                        paramTypes("android.os.Bundle")
                    }
                }.size,
            )
        }
        sample(Hosts.Telephony, "17.13.0") {
            val pim = "com.android.phone.PhoneInterfaceManager"
            for (name in listOf("getNetworkCountryIsoForPhone", "getServiceStateForSlot")) {
                assertTrue(
                    "$pim.$name",
                    dex.findMethod { matcher { declaredClass = pim; this.name = name } }.isNotEmpty(),
                )
            }
        }
        sample(Hosts.Ui, "17.99.02.1020") {
            assertEquals(
                1,
                dex.findMethod {
                    matcher {
                        declaredClass = "com.android.systemui.Dependency"
                        name = "getDependencyInner"
                        paramTypes("java.lang.Object")
                    }
                }.size,
            )
            assertTrue(
                dex.findMethod {
                    matcher {
                        declaredClass = "com.android.systemui.plugins.ActivityStarter"
                        name = "postStartActivityDismissingKeyguard"
                        paramTypes("android.content.Intent", "int")
                    }
                }.isNotEmpty(),
            )
        }
    }

    @Test fun cloneFacadeExcludesSettingsProvider() = sample(Hosts.Clones, "17.00.009") {
        val read = one("java.util.List", 0, "getAllowedMultiApp=", "API")
        assertTrue(read.invokes.any { it.name == "getMultiAppList" })
        val limited = one("boolean", 0, "oplus.software.multiapp_max_open_number_limited")
        assertEquals(1, dex.findMethod {
            matcher {
                declaredClass = limited.className
                returnType = "int"
                paramCount = 0
                addInvoke { declaredClass = "com.oplus.multiapp.OplusMultiAppManager"; name = "getMaxCreateNum" }
            }
        }.size)
    }

    @Test fun batteryUsesCurrentThresholdAndRestorationPaths() = sample(Hosts.Battery, "1.3.7") {
        if (Build.MODEL == "PYB110" && Build.DISPLAY.contains("17.0.2.301")) {
            val pm = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
            val ui = ComponentName(Hosts.Battery, "com.oplus.powermanager.fuelgaue.BatteryHealthActivity")
            assertEquals(Hosts.SharedPower, pm.getApplicationInfo(Hosts.Battery, 0).processName)
            assertEquals(Hosts.BatteryUi, pm.getActivityInfo(ui, 0).processName)
        }
        val auto = one("void", 0, "AutoSwitchCenter", "handleMode")
        assertTrue(auto.invokes.any { it.name == "z" && it.returnTypeName == "boolean" && it.className == auto.className })
        one("void", 0, "loadRestrictPlugin", "loadRestrictPlugin onPluginConnected")
        one("void", 3, "restoreDftDozeWhiteList: listDftDozeWL=", "restoreDftDozeWhiteList: isDftWL=")
        val index = dex.findMethod {
            matcher { declaredClass = "com.oplus.powermanager.fuelgaue.PowerSearchIndexablesProvider"; name = "agentAvailable" }
        }.single()
        assertTrue(index.invokes.any { it.className.startsWith("com.oplus.agent.") &&
            it.callers.any { caller -> caller.className.endsWith(".PowerConsumptionActivity") } })
    }

    @Test fun trafficInlineAndLegacySwitchesRemainDistinct() = sample(Hosts.Traffic, "17.7.1") {
        one("boolean", 2, "IgnoreGmsUserSet")
        one("boolean", 2, "isKeepWifiAppByPackageInfo: context or packageInfo is null")
        one("boolean", 2, "isKeepWifiAppByUid: context is null or invalid uid=")
        one("void", 1, "/api/client/app-disabled/v1/query-all")
        one("void", 2, "setAppNetworkStateList")
        one("java.util.ArrayList", 1, "getStringListForFeature error:")
        val data = one("long", 2, "com.oplus.trafficmonitor.customize_traffic_limit")
        val gate = one("boolean", 0, "com.oplus.trafficmonitor.customize_roaming_reduction")
        val create = gate.callers.single { it.className.endsWith(".OplusAppDataUsage") && it.name == "onCreate" }
        val select = one("void", 3, "setBackgroundDataType uid: ").callers.single {
            it.className == create.className && it.paramCount == 3
        }
        val receiver = one("void", 2, "com.oplus.trafficmonitor.customize_roaming_reduction", "oplus.intent.acton.RoamingState")
        val flags = gate.invokes.filter { it.returnTypeName == "boolean" }
        fun MethodData.has(other: MethodData) = invokes.any { it.descriptor == other.descriptor }
        assertEquals(1, flags.count { it.paramCount == 0 && create.has(it) && select.has(it) })
        assertEquals(1, flags.count { it.paramCount == 3 && receiver.has(it) && data.has(it) })
    }

    @Test fun updaterDistinguishesMessagesAndDiscovery() = sample(Hosts.Updater, "17.0.4") {
        val local = localUpdateTargets()
        assertEquals("onMenuItemClick", local.picker.name)
        val preflight = checkNotNull(local.preflight)
        assertEquals("run", preflight.name)
        val root = updaterRootTarget()
        assertEquals("boolean", root.returnTypeName)
        assertEquals(listOf("android.content.Context"), root.paramTypeNames)
        val report = updaterBootloaderReportTarget(local.gate)
        assertEquals(report.descriptor, updaterBootloaderReportTarget().descriptor)
        assertNotEquals(local.gate.descriptor, report.descriptor)
        assertEquals(local.gate.className, report.className)
        assertEquals(root.className, report.className)
        assertEquals(5, updaterRequestTarget().paramCount)
        val callers = local.gate.callers
        assertTrue(callers.any { it.descriptor == local.picker.descriptor })
        assertTrue(callers.any { it.descriptor == preflight.descriptor })
        assertTrue(callers.any { it.className.startsWith("com.oplus.ota.query.") })
        assertTrue(callers.any { it.usingStrings.contains("vab update, dm-verity disable cannot update") })
        one("boolean", 1, "auto_download_network_type")
        one("boolean", 1, "isNightUpdateEnabledByUserAndServer context null")
        one("void", 1, "MSG_OTA_START_INSTALL", "MSG_OTA_START_AUTO_DOWNLOAD , state = ")
        one("void", 0, "ota has shelfOTA version!", "query_version_update")
        one("int", 2, "QueryOTAUpdateRunnableisDisableMajorvu value is true, abandon OSCrossUpgrade or AndroidCrossUpgrade")
        one("void", 1, "dataType = ", "OTA_NoticeAlertDialog")
        one("void", 1, "Is manualDownloaded no need to showNoticeAutoInstallDialog.")
        one("void", 1, "sellMode has disable showNotifyDownloadDialog")
        one("android.os.Bundle", 2, "OpexRequest", "client is null.")
        one("com.oplus.ota.opex.OpexPackageHelper\$OpexIdCompareResult", 2, "lastRecordOpexIdSet ", "opexPackage")
    }

    @Test fun systemFileDispatcherIsSeparate() = sample(Hosts.SystemFiles, "17.0.30") {
        val task = one("void", 3, "can not handle this task: ")
        assertEquals("com.oplusos.sau.opex.service.OpexWorkService", task.paramTypeNames.first())
    }

    @Test fun weatherRetainsNativeSizeChecksAndSplashCallback() = sample(Hosts.Weather, "17.15.10") {
        val config = dex.findMethod {
            matcher { declaredClass = "com.oplus.weather.uiconfig.UIConfigManager"; name = "getLocalDay15ExpandConfig" }
        }.single()
        assertTrue(config.callers.any { it.name == "isAllow15DayExpand" })
        val splash = dex.findMethod {
            matcher { declaredClass = "com.oplus.weather.ad.splash.SplashAdManager"; name = "createSplashView" }
        }.single()
        val callback = splash.paramTypeNames.last()
        assertEquals(1, dex.findMethod {
            matcher { declaredClass = callback; name = "invoke"; paramCount = 0 }
        }.size)
    }
}

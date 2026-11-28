package com.kiro.finddevicetracker.maps

/**
 * 地图 Provider 注册表 —— 扩展点。
 * 从原项目 FindDeviceTracker 完全迁移。
 */
object MapProviderRegistry {

    private val providers = linkedMapOf<String, MapProvider>()

    init {
        register(BaiduMapProvider())
        register(AmapProvider())
        register(TencentMapProvider())
        register(SystemMapProvider())
    }

    fun register(provider: MapProvider) {
        providers[provider.id] = provider
    }

    fun all(): List<MapProvider> = providers.values.toList()

    fun get(id: String): MapProvider? = providers[id]

    fun preferredOrder(preferredId: String?): List<MapProvider> {
        val list = all().toMutableList()
        if (preferredId != null) {
            list.find { it.id == preferredId }?.let { pref ->
                list.remove(pref)
                list.add(0, pref)
            }
        }
        return list.sortedBy { if (it.id == "system") 1 else 0 }
    }
}

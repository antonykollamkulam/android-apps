
    fun setViewport(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        _state.update { it.copy(viewportW = width, viewportH = height) }
    }

    fun setBaseFov(degrees: Double) {
        if (degrees !in 8.0..120.0) return
        baseFovDeg = degrees
        _state.update { it.copy(horizontalFov = zoomedHorizontalFovDeg(degrees, it.zoomRatio)) }
    }

    fun setZoomRange(min: Double, max: Double) {
        val lo = min.coerceAtLeast(0.5)
        val hi = max.coerceAtLeast(lo)
        _state.update { it.copy(minZoom = lo, maxZoom = hi, zoomRatio = it.zoomRatio.coerceIn(lo, hi)) }
    }

    fun setZoom(ratio: Double) {
        val s = _state.value
        val clamped = ratio.coerceIn(s.minZoom, s.maxZoom.coerceAtLeast(s.minZoom))
        _state.update { it.copy(zoomRatio = clamped, horizontalFov = zoomedHorizontalFovDeg(baseFovDeg, clamped)) }
    }

    fun pinchBy(factor: Double) {
        if (factor <= 0.0 || factor == 1.0) return
        setZoom(_state.value.zoomRatio * factor)
    }

    fun setDisplayRotation(degrees: Int) {
        orientation.displayRotationDeg = degrees
    }

    fun applyScene(scene: String?) {
        if (scene.isNullOrBlank()) return
        lastScene = scene
        demoLock = scene != "live"
        _state.update {
            it.copy(
                demo = demoLock,
                sheet = Sheet.None,
                route = Route.Camera,
                showCamera = false,
                message = null,
                tapMode = false,
                measure = null,
            )
        }
        when (scene) {
            "main" -> {
                _state.update { it.copy(backdrop = "bg_rock_85.jpg", pose = PoseFix(202.0, -12.0, accuracyDeg = 3.0, level = AccuracyLevel.High)) }
                applyViewpoint(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, true)
                aimHome()
            }
            "search" -> {
                _state.update {
                    it.copy(
                        backdrop = "bg_rock_85.jpg",
                        pose = PoseFix(202.0, -12.0, accuracyDeg = 3.0, level = AccuracyLevel.High),
                        sheet = Sheet.Search,
                        searchQuery = "Pezh",
                        googleResults = listOf(
                            PlaceSuggestion("demo-home", "Pezhathumavu", "Kerala, India", "Pezhathumavu, Kerala, India"),
                        ),
                        googleEnabled = true,
                    )
                }
                applyViewpoint(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, true)
                aimHome()
                onQueryChange("Pezh", keepDemoGoogle = true)
            }
            "offscreen" -> {
                _state.update { it.copy(backdrop = "bg_rock_15.jpg", pose = PoseFix(264.0, -6.0, accuracyDeg = 3.0, level = AccuracyLevel.High)) }
                applyViewpoint(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, true)
                aimHome()
            }
            "tap" -> {
                val observer = directGeodesic(LatLon(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON), 232.0, 1_200.0)
                _state.update {
                    it.copy(
                        backdrop = "bg_peak.jpg",
                        pose = PoseFix(52.0, 8.0, accuracyDeg = 3.0, level = AccuracyLevel.High),
                        tapMode = true,
                        sheet = Sheet.Measure,
                    )
                }
                applyViewpoint(observer.latitude, observer.longitude, true)
                viewModelScope.launch {
                    delay(50)
                    measureAt(_state.value.viewportW / 2f, _state.value.viewportH * 0.34f, longPress = false, dragging = false)
                }
            }
            "calibrate" -> {
                _state.update {
                    it.copy(
                        backdrop = "bg_peak.jpg",
                        sheet = Sheet.Calibration,
                        pose = PoseFix(52.0, -4.0, accuracyDeg = 9.0, level = AccuracyLevel.Low),
                    )
                }
                applyViewpoint(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, true)
                refreshSun()
            }
            "favorites" -> {
                applyViewpoint(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, true)
                _state.update { it.copy(route = Route.Favorites, pose = PoseFix(202.0, -12.0)) }
            }
            "map" -> {
                applyViewpoint(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, true)
                _state.update { it.copy(route = Route.Map) }
            }
            "settings" -> _state.update { it.copy(route = Route.Settings) }
            "sun" -> {
                _state.update { it.copy(backdrop = "bg_peak.jpg", sheet = Sheet.Sun, pose = PoseFix(244.0, 10.0)) }
                applyViewpoint(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, true)
                refreshSun()
            }
            "pin" -> {
                _state.update { it.copy(backdrop = "bg_valley.jpg", pose = PoseFix(32.0, -4.0, accuracyDeg = 3.0, level = AccuracyLevel.High)) }
                applyViewpoint(Canon.HOME_LAT, Canon.HOME_LON, true)
                setZoom(1.0)
    // target's true projection. Hollow dots start where the terrain hides the sightline.
    // Only while the target is in the frame. An off-screen end used to run the
    // dots up behind the turn card and off the top edge.
    if (end.onScreen && end.depthM > 0.4) {
        val landscape = state.viewportW > state.viewportH
        val startX = state.viewportW / 2f
        val startY = state.viewportH * if (landscape) 0.58f else 0.56f
        val topClear = state.viewportH * if (landscape) 0.18f else 0.14f
        val hideFrom = if (hidden && occluder != null && geo.distanceM > 1) occluder / geo.distanceM else 2.0
        val steps = 34
        for (i in 1..steps) {
            val f = i / steps.toFloat()
            val x = startX + (end.x - startX) * f
            val y = startY + (end.y - startY) * f
            if (y < topClear || x < 0f || x > state.viewportW) continue
            dots += Triple(x, y, hidden && f >= hideFrom)
        }
    }
    val ground = observer.groundM
    val below = if (ground != null && target.elevationM != null) ground - target.elevationM else null
    return Proj(
        onScreen = end.onScreen,
        x = end.x,
        y = end.y,
        distanceM = geo.distanceM,
        bearing = geo.bearingDeg,
        elevationM = target.elevationM,
        hidden = hidden,
        phrase = state.los?.let { occlusionPhrase(it) } ?: "Terrain not loaded",
        belowM = below,
        label = IndexedPlace(target.name, target.name, target.subtitle, target.latitude, target.longitude, target.elevationM, target.kind, "target"),
        edgeFraction = anchor.fraction,
        turn = turnGuidance(state.pose.headingDeg, geo.bearingDeg).sentence,
        samples = dots,
    )
}

@Composable
private fun ArLayer(state: UiState, projection: Proj?) {
    Canvas(Modifier.fillMaxSize()) {
        projection?.samples?.forEach { (x, y, hollow) ->
            val radius = 5.5f
            if (hollow) {
                drawCircle(Color(0x59202840), radius, Offset(x, y))
                drawCircle(Blue, radius, Offset(x, y), style = Stroke(1.7f))
            } else {
                drawCircle(Blue, radius, Offset(x, y))
                drawCircle(Color.White.copy(0.85f), radius, Offset(x, y), style = Stroke(1.1f))
            }
        }
        if (projection != null && projection.onScreen) {
            val c = Offset(projection.x, projection.y)
            drawCircle(Blue.copy(0.35f), 22f, c, style = Stroke(1.4f))
            drawCircle(Blue, 5f, c)
            drawCircle(Color.White, 5f, c, style = Stroke(1.6f))
        }
        if (state.tapMode) {
            val c = center
            drawCircle(Color.White.copy(0.9f), 22f, c, style = Stroke(1.6f))
            drawCircle(Color.White, 3f, c)
        }
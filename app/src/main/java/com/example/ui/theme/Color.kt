package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Primary Light-Only Enterprise Design System Palette
val BrandPrimary = Color(0xFF2563EB)       // Deep Blue
val BrandPrimaryLight = Color(0xFFEFF6FF)  // Soft Blue Tint for cards/highlights
val BrandPrimaryDarkInk = Color(0xFF1E3A8A)
val BrandAccent = Color(0xFF0EA5E9)        // Sky Blue highlights
val BrandAccentLight = Color(0xFFE0F2FE)
val BrandAccentInk = Color(0xFF0369A1)

val BrandSuccess = Color(0xFF16A34A)       // Green (stock in / positive)
val BrandSuccessLight = Color(0xFFDCFCE7)
val BrandSuccessInk = Color(0xFF15803D)

val BrandWarning = Color(0xFFF59E0B)       // Amber (low stock alerts / warnings)
val BrandWarningLight = Color(0xFFFEF3C7)
val BrandWarningInk = Color(0xFFB45309)

val BrandDanger = Color(0xFFDC2626)        // Red (stock out / errors)
val BrandDangerLight = Color(0xFFFEE2E2)
val BrandDangerInk = Color(0xFFB91C1C)

// Light Theme Surfaces & Typography Inks
val CanvasLight = Color(0xFFF8FAFC)        // Near-white page background
val SurfaceCardLight = Color(0xFFFFFFFF)   // Pure white card background
val SurfaceMutedLight = Color(0xFFF1F5F9)  // Subtle muted surface / chip track
val InkPrimaryLight = Color(0xFF0F172A)    // Near-black text primary
val InkSecondaryLight = Color(0xFF64748B)  // Slate gray text secondary
val OutlineLight = Color(0xFFE2E8F0)       // Subtle divider & card border
val OutlineStrongLight = Color(0xFFCBD5E1)

// Semantic Aliases Preserved Across Existing Modules
val DeepSlateNavy = BrandPrimary
val SlateCobalt = BrandPrimary
val SlateMist = BrandPrimaryLight
val SlateCobaltDeep = BrandPrimaryDarkInk
val SignalOrange = BrandWarningInk
val WarmAmberSoft = BrandWarningLight

val EmeraldSync = BrandSuccess
val EmeraldSoft = BrandSuccessLight
val AmberShortage = BrandWarningInk
val AmberShortageSoft = BrandWarningLight
val CrimsonAlert = BrandDanger
val CrimsonSoft = BrandDangerLight
val PendingInkLight = InkSecondaryLight
val PendingBgLight = SurfaceMutedLight
val PurpleRecountInk = Color(0xFF6D28D9)
val PurpleRecountSoft = Color(0xFFF3E8FF)
val PurpleRecountBorder = BrandWarning
val FefoTealInk = BrandAccentInk
val FefoTealSoft = BrandAccentLight

// Chart & KPI Semantic Tints
val BrandSkyDeep = Color(0xFF0284C7)
val BrandCobaltDeep = Color(0xFF1D4ED8)
val BrandSuccessSoftTint = Color(0xFFECFDF5)
val BrandAccentSoftTint = Color(0xFFF0F9FF)
val BrandWarningSoftTint = Color(0xFFFFFBEB)
val BrandDangerSoftTint = Color(0xFFFEF2F2)

// Dark Document Studio & Fullscreen Scan Viewer Tokens
val StudioCanvasDark = Color(0xFF0F172A)
val StudioCanvasBlack = Color(0xFF020617)
val StudioOverlayScrim = Color(0xCC0F172A)
val StudioCropActive = Color(0xFF4ADE80)
val StudioOnDark = Color(0xFFFFFFFF)

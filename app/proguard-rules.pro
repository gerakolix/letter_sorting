# Release builds do not shrink code (isMinifyEnabled = false), so no keep rules are needed.
# If minification is switched on later, ML Kit and kotlinx.serialization both ship their own
# consumer rules, and the @Serializable classes in .data are the ones to verify first.

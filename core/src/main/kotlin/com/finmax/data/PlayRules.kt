package com.finmax.data

object PlayRules {
    /**
     * Whether an original file that has just opened should come converted from the server instead: it has a
     * picture the player didn't find, or it can't be skipped in. Some files are built so that nothing fails and
     * the screen stays black.
     */
    fun convert(hasPicture: Boolean, foundPicture: Boolean, canSkip: Boolean) = (hasPicture && !foundPicture) || !canSkip
}

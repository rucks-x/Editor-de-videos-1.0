package com.vagabundogames.editor.core.model

import java.util.UUID

object Ids {
    fun new(): String = UUID.randomUUID().toString()
}

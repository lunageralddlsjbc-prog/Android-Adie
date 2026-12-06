package com.adie.builder.nativebridge

object NativeEngine {
    init {
        System.loadLibrary("adie_native")
    }

    external fun getNativeEngineInfo(): String
    external fun scanCodeIssues(code: String, filename: String): String
    external fun computeIntegrityHash(input: String): String
}

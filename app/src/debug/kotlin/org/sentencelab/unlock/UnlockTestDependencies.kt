package org.sentencelab.unlock

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import org.sentencelab.storage.LabRepository
import org.sentencelab.storage.PreferenceStore

/** In-process access for instrumented tests; not packaged in release builds. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface UnlockTestDependencies {
    fun repository(): LabRepository
    fun preferences(): PreferenceStore
}

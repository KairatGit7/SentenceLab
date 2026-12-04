package org.sentencelab

import android.app.Application
import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import org.sentencelab.storage.ENGLISH_CATALOG_MIGRATION
import org.sentencelab.storage.LabDatabase
import org.sentencelab.storage.LabRepository
import org.sentencelab.storage.PreferenceStore

@HiltAndroidApp
class SentenceLabApp : Application()

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): LabDatabase =
        Room.databaseBuilder(context, LabDatabase::class.java, "sentencelab.db")
            .addMigrations(ENGLISH_CATALOG_MIGRATION).build()

    @Provides @Singleton
    fun repository(@ApplicationContext context: Context, database: LabDatabase): LabRepository =
        LabRepository(context, database)

    @Provides @Singleton
    fun preferences(@ApplicationContext context: Context): PreferenceStore = PreferenceStore(context)
}

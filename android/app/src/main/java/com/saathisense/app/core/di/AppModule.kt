package com.saathisense.app.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import com.saathisense.app.BuildConfig
import com.saathisense.app.core.supabase
import com.saathisense.app.data.api.SaathiSenseApi
import com.saathisense.app.data.room.AppDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideSupabaseClient(): SupabaseClient = supabase

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create {
            File(context.filesDir, "datastore/saathisense_prefs.preferences_pb")
        }

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "saathisense.db")
            // TODO before pilot: replace with addMigrations(MIGRATION_1_2) to preserve
            // any development test data collected on schema version 1.
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    @Singleton
    fun provideCheckInDao(db: AppDatabase) = db.checkInDao()

    @Provides
    @Singleton
    fun provideDailySignalDao(db: AppDatabase) = db.dailySignalDao()

    @Provides
    @Singleton
    fun provideGdsResponseDao(db: AppDatabase) = db.gdsResponseDao()

    @Provides
    @Singleton
    fun provideOkHttpClient(supabaseClient: SupabaseClient): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BODY
            })
            .addInterceptor { chain ->
                // Attach the Supabase session access token to every backend request.
                val token = supabaseClient.auth.currentAccessTokenOrNull()
                val req = if (token != null) {
                    chain.request().newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build()
                } else {
                    chain.request()
                }
                chain.proceed(req)
            }
            .build()

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.BACKEND_BASE_URL)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    @Provides
    @Singleton
    fun provideApi(retrofit: Retrofit): SaathiSenseApi =
        retrofit.create(SaathiSenseApi::class.java)
}

package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name and build metadata from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("Unblock!", context.getString(R.string.app_name))
    assertEquals("com.znraznra.unblock", BuildConfig.APPLICATION_ID)
    assertEquals("znraznra", BuildConfig.DEVELOPER_NAME)
    assertEquals("unblock", BuildConfig.PROJECT_SLUG)
    assertEquals("Unblock!", BuildConfig.APP_DISPLAY_NAME)
  }
}

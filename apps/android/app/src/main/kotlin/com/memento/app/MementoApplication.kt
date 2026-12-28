package com.memento.app

import android.app.Application

/**
 * Memento Android application entry point.
 * Keeps startup lightweight and defers MediaStore/WorkManager work off the main thread.
 */
class MementoApplication : Application()

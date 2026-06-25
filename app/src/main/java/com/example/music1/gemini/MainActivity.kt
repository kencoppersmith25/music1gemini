package com.example.music1.gemini

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.music1.gemini.ui.theme.UserScreen
import com.example.music1.gemini.ui.theme.Music1Theme
import android.util.Log

class MainActivity : AppCompatActivity() {
    private val viewModel: RadioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("MainActivity", "Launch Sequence Initiated")
        
        viewModel.radioController.onExit = { 
            Log.d("KENCHECK", "Activity Finish Called")
            finish() 
        }

        try {
            setContent {
                Music1Theme {
                    UserScreen(viewModel.radioController)
                }
            }
        } catch (e: Throwable) {
            Log.e("MainActivity", "UI CRASH", e)
        }
    }
}

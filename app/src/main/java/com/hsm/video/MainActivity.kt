
package com.hsm.video

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            HSMVideoApp()
        }
    }
}

@Composable
fun HSMVideoApp() {
    var darkMode by remember { mutableStateOf(true) }
    var language by remember { mutableStateOf("العربية") }

    val background = if (darkMode) Color(0xFF10131C) else Color(0xFFF5F5F5)
    val foreground = if (darkMode) Color.White else Color(0xFF151515)

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "HSM VIDEO",
                fontSize = 30.sp,
                color = Color(0xFF19C5A5)
            )

            Spacer(Modifier.height(8.dp))

            Text(
                "Professional Video Editor",
                color = foreground
            )

            Spacer(Modifier.height(30.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Color(0xFF252B3A),
                        RoundedCornerShape(18.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "معاينة الفيديو",
                    color = Color.White,
                    fontSize = 20.sp
                )
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = { },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("اختيار فيديو")
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = { },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("قص الفيديو")
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = { darkMode = !darkMode },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (darkMode) "الوضع الفاتح" else "الوضع الداكن")
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = {
                    language =
                        if (language == "العربية") "English"
                        else "العربية"
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Language: $language")
            }

            Spacer(Modifier.weight(1f))

            Text(
                "HSM TECHNOLOGY © 2026",
                color = Color.Gray,
                fontSize = 12.sp
            )
        }
    }
}

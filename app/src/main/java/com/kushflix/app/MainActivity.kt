package com.kushflix.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF080B13)
private val Panel = Color(0xFF151B2A)
private val Accent = Color(0xFF7657FF)
private val Muted = Color(0xFF9AA4B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KushflixApp() }
    }
}

@Composable
fun KushflixApp() {
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val titles = listOf("Home", "Explore", "Downloads", "Profile")

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Ink,
            surface = Panel,
            primary = Accent,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF101522)) {
                    val icons = listOf(Icons.Default.Home, Icons.Default.Explore, Icons.Default.Download, Icons.Default.Person)
                    titles.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icons[index], contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White,
                                selectedTextColor = Color.White,
                                indicatorColor = Accent,
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            when (selectedTab) {
                0 -> HomeScreen(query, { query = it }, Modifier.padding(padding))
                1 -> ExploreScreen(query, { query = it }, Modifier.padding(padding))
                2 -> SimpleScreen("Your downloads", "Offline titles will appear here once download support is added.", Modifier.padding(padding))
                else -> SimpleScreen("Your profile", "Profiles, sign-in and watch history are planned for a later milestone.", Modifier.padding(padding))
            }
        }
    }
}

@Composable
private fun HomeScreen(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val rows = listOf("Trending now", "Popular movies", "Series to explore", "Documentaries")
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("KUSH", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
            Text("FLIX", color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.weight(1f))
            Text("●", color = Accent, fontSize = 16.sp)
        }
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = query, onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search movies and series", color = Muted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Muted) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Accent,
                unfocusedBorderColor = Color(0xFF30394D),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            )
        )
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier.fillMaxWidth().height(190.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(Color(0xFF34256C), Color(0xFF151B2A), Color(0xFF101522))
                    ), RoundedCornerShape(22.dp)
                ).padding(18.dp),
            contentAlignment = Alignment.BottomStart
        ) {
            Column {
                Text("YOUR NEXT STORY STARTS HERE", color = Color(0xFFD5CCFF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Discover something
worth watching.", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
                Spacer(Modifier.height(8.dp))
                Text("KUSHFLIX • MOVIES & SERIES", color = Muted, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(22.dp))
        rows.forEach { section ->
            Text(section, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items((1..5).toList()) { number ->
                    Box(
                        Modifier.width(118.dp).height(145.dp)
                            .background(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(
                                        listOf(Color(0xFF4B3A86), Color(0xFF1E5266), Color(0xFF6A354B), Color(0xFF334B78), Color(0xFF5B4930))[number - 1],
                                        Panel
                                    )
                                ), RoundedCornerShape(14.dp)
                            ).padding(10.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Text("Coming soon", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ExploreScreen(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(18.dp)) {
        Text("Explore", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query, onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search the catalogue") },
            singleLine = true
        )
        Spacer(Modifier.height(18.dp))
        Text("Browse by category", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        listOf("Action", "Drama", "Comedy", "Documentary", "Animation", "Family").forEach {
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clickable { onQuery(it) },
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Text(it, Modifier.padding(18.dp), color = Color.White)
            }
        }
    }
}

@Composable
private fun SimpleScreen(title: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(message, color = Muted, fontSize = 14.sp)
    }
}

package com.example.travelupa

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.travelupa.ui.theme.TravelupaTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.FileOutputStream
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseApp.initializeApp(this)
        val currentUser = FirebaseAuth.getInstance().currentUser

        setContent {
            TravelupaTheme {
                AppNavigation(currentUser = currentUser)
            }
        }
    }
}

// Data Class
data class TempatWisata(
    val id: String = "",
    val nama: String = "",
    val deskripsi: String = "",
    val gambarUriString: String? = null
)

// --- HELPER FUNCTIONS (Logic Simpan Gambar) ---

// 1. Ubah Bitmap (Hasil Kamera) jadi Uri File
fun bitmapToUri(context: Context, bitmap: Bitmap): Uri {
    // Buat file sementara di cache
    val file = File(context.cacheDir, "foto_kamera_${System.currentTimeMillis()}.jpg")
    val stream = FileOutputStream(file)
    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, stream)
    stream.close()
    return Uri.fromFile(file)
}

// 2. Simpan Uri (Galeri/Kamera) ke Penyimpanan Internal (Supaya awet)
fun saveImageLocally(context: Context, uri: Uri): String {
    try {
        val inputStream = context.contentResolver.openInputStream(uri)
        val file = File(context.filesDir, "image_${System.currentTimeMillis()}.jpg")
        val outputStream = FileOutputStream(file)
        inputStream?.use { input ->
            outputStream.use { output ->
                input.copyTo(output)
            }
        }
        return file.absolutePath
    } catch (e: Exception) {
        e.printStackTrace()
        return ""
    }
}

// 3. Upload Logic (Room + Firestore)
fun uploadImageToFirestore(
    firestore: FirebaseFirestore,
    context: Context,
    imageUri: Uri,
    tempatWisata: TempatWisata,
    onSuccess: () -> Unit,
    onFailure: (Exception) -> Unit
) {
    val db = Room.databaseBuilder(context, AppDatabase::class.java, "travelupa-database").build()
    val imageDao = db.imageDao()

    CoroutineScope(Dispatchers.IO).launch {
        try {
            // A. Simpan ke HP
            val localPath = saveImageLocally(context, imageUri)

            // B. Simpan ke Room
            if (localPath.isNotEmpty()) {
                imageDao.insert(ImageEntity(localPath = localPath))
            }

            // C. Kirim ke Firestore
            val updatedTempat = tempatWisata.copy(gambarUriString = localPath)
            firestore.collection("tempat_wisata").add(updatedTempat)
                .addOnSuccessListener {
                    CoroutineScope(Dispatchers.Main).launch { onSuccess() }
                }
                .addOnFailureListener { e ->
                    CoroutineScope(Dispatchers.Main).launch { onFailure(e) }
                }
        } catch (e: Exception) {
            CoroutineScope(Dispatchers.Main).launch { onFailure(e) }
        }
    }
}

// --- NAVIGASI ---
@Composable
fun AppNavigation(currentUser: FirebaseUser?) {
    val navController = rememberNavController()
    val startDestination = if (currentUser != null) "home" else "greeting"

    NavHost(navController = navController, startDestination = startDestination) {
        composable("greeting") { GreetingScreen(onStart = { navController.navigate("login") }) }
        composable("login") {
            LoginScreen(
                onLoginSuccess = { navController.navigate("home") { popUpTo("greeting") { inclusive = true } } },
                onNavigateToRegister = { navController.navigate("register") }
            )
        }
        composable("register") {
            RegisterScreen(
                onRegisterSuccess = { navController.navigate("home") { popUpTo("greeting") { inclusive = true } } },
                onBackToLogin = { navController.popBackStack() }
            )
        }
        composable("home") {
            RekomendasiTempatScreen(
                onLogout = {
                    FirebaseAuth.getInstance().signOut()
                    navController.navigate("login") { popUpTo("home") { inclusive = true } }
                }
            )
        }
    }
}

// --- SCREENS ---

@Composable
fun GreetingScreen(onStart: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Selamat Datang di Travelupa!", style = MaterialTheme.typography.h4)
            Text("Solusi buat kamu yang lupa kemana-mana", style = MaterialTheme.typography.h6)
        }
        Button(onClick = onStart, modifier = Modifier.padding(bottom = 16.dp).align(Alignment.BottomCenter)) { Text("Mulai") }
    }
}

@Composable
fun LoginScreen(onLoginSuccess: () -> Unit, onNavigateToRegister: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Login Travelupa", style = MaterialTheme.typography.h4)
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") })
        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation())
        if (isLoading) CircularProgressIndicator() else {
            Button(onClick = {
                isLoading = true
                coroutineScope.launch {
                    try { FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password).await(); isLoading = false; onLoginSuccess() }
                    catch (e: Exception) { isLoading = false }
                }
            }) { Text("Masuk") }
            TextButton(onClick = onNavigateToRegister) { Text("Daftar") }
        }
    }
}

@Composable
fun RegisterScreen(onRegisterSuccess: () -> Unit, onBackToLogin: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Daftar Akun", style = MaterialTheme.typography.h4)
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") })
        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") })
        Button(onClick = {
            coroutineScope.launch { try { FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password).await(); onRegisterSuccess() } catch (e: Exception) {} }
        }) { Text("Daftar") }
        TextButton(onClick = onBackToLogin) { Text("Login") }
    }
}

@Composable
fun RekomendasiTempatScreen(onLogout: () -> Unit) {
    val firestore = FirebaseFirestore.getInstance()
    var daftarTempatWisata by remember { mutableStateOf(listOf<TempatWisata>()) }
    var showTambahDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        firestore.collection("tempat_wisata").addSnapshotListener { snapshot, _ ->
            if (snapshot != null) {
                daftarTempatWisata = snapshot.documents.map { doc -> doc.toObject(TempatWisata::class.java)!!.copy(id = doc.id) }
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Daftar Wisata") }, actions = { IconButton(onClick = onLogout) { Text("Keluar", color = Color.White) } }) },
        floatingActionButton = { FloatingActionButton(onClick = { showTambahDialog = true }) { Icon(Icons.Filled.Add, contentDescription = "Tambah") } }
    ) { paddingValues ->
        LazyColumn(modifier = Modifier.padding(paddingValues).padding(16.dp)) {
            items(daftarTempatWisata) { tempat -> TempatItemEditable(tempat) }
        }

        if (showTambahDialog) {
            TambahTempatWisataDialog(
                onDismiss = { showTambahDialog = false },
                onTambah = { nama, deskripsi, uri ->
                    if (uri != null) {
                        val tempatBaru = TempatWisata(nama = nama, deskripsi = deskripsi)
                        uploadImageToFirestore(firestore, context, uri, tempatBaru,
                            onSuccess = { Toast.makeText(context, "Berhasil!", Toast.LENGTH_SHORT).show(); showTambahDialog = false },
                            onFailure = { Toast.makeText(context, "Gagal!", Toast.LENGTH_SHORT).show() }
                        )
                    } else { Toast.makeText(context, "Foto wajib diisi!", Toast.LENGTH_SHORT).show() }
                }
            )
        }
    }
}

@Composable
fun TempatItemEditable(tempat: TempatWisata) {
    val firestore = FirebaseFirestore.getInstance()
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), elevation = 4.dp) {
        Column(modifier = Modifier.padding(16.dp)) {
            val painter = if (tempat.gambarUriString != null) rememberAsyncImagePainter(tempat.gambarUriString) else painterResource(R.drawable.ic_launcher_background)
            Image(painter = painter, contentDescription = null, modifier = Modifier.fillMaxWidth().height(200.dp), contentScale = ContentScale.Crop)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tempat.nama, style = MaterialTheme.typography.h6)
                    Text(tempat.deskripsi, style = MaterialTheme.typography.body2)
                }
                Box {
                    IconButton(onClick = { expanded = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Menu") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(onClick = {
                            expanded = false
                            if (tempat.id.isNotEmpty()) firestore.collection("tempat_wisata").document(tempat.id).delete()
                            Toast.makeText(context, "Data terhapus!", Toast.LENGTH_SHORT).show()
                        }) { Text("Hapus") }
                    }
                }
            }
        }
    }
}

// --- BAGIAN UTAMA BAB 9: Dialog dengan Kamera ---
@Composable
fun TambahTempatWisataDialog(onDismiss: () -> Unit, onTambah: (String, String, Uri?) -> Unit) {
    var nama by remember { mutableStateOf("") }
    var deskripsi by remember { mutableStateOf("") }
    var gambarUri by remember { mutableStateOf<Uri?>(null) }
    var isUploading by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // 1. Launcher Galeri
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if(uri != null) gambarUri = uri
    }

    // 2. Launcher Kamera
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            val uri = bitmapToUri(context, bitmap)
            gambarUri = uri
        }
    }

    // 3. Launcher Izin (BARU: Untuk minta izin kamera)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            // Kalau user klik "Allow", langsung buka kamera
            cameraLauncher.launch(null)
        } else {
            // Kalau user tolak, kasih tau
            Toast.makeText(context, "Izin kamera ditolak!", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Wisata") },
        text = {
            Column {
                TextField(value = nama, onValueChange = { nama = it }, label = { Text("Nama") })
                Spacer(modifier = Modifier.height(8.dp))
                TextField(value = deskripsi, onValueChange = { deskripsi = it }, label = { Text("Deskripsi") })
                Spacer(modifier = Modifier.height(16.dp))

                // Preview Gambar
                if (gambarUri != null) {
                    Image(painter = rememberAsyncImagePainter(gambarUri), contentDescription = null, modifier = Modifier.height(150.dp).fillMaxWidth(), contentScale = ContentScale.Crop)
                } else {
                    Box(modifier = Modifier.height(100.dp).fillMaxWidth().padding(4.dp), contentAlignment = Alignment.Center) { Text("Belum ada foto") }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    // Tombol Galeri
                    Button(onClick = { galleryLauncher.launch("image/*") }) {
                        Icon(Icons.Filled.Image, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Galeri")
                    }

                    // Tombol Kamera (DENGAN PENGECEKAN IZIN)
                    Button(onClick = {
                        // Cek apakah izin sudah punya?
                        val permissionCheckResult = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)

                        if (permissionCheckResult == PackageManager.PERMISSION_GRANTED) {
                            // Jika sudah punya izin, langsung buka kamera
                            cameraLauncher.launch(null)
                        } else {
                            // Jika belum, MINTA IZIN DULU
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Kamera")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (nama.isNotBlank() && gambarUri != null) { isUploading = true; onTambah(nama, deskripsi, gambarUri) } }, enabled = !isUploading) {
                if (isUploading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White) else Text("Simpan")
            }
        },
        dismissButton = { Button(onClick = onDismiss) { Text("Batal") } }
    )
}
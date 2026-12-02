package com.example.petakampus   // ganti sesuai package proyekmu

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.location.Location
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.MapInitOptions
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.plugin.annotation.annotations
import com.mapbox.maps.plugin.annotation.generated.OnPointAnnotationClickListener
import com.mapbox.maps.plugin.annotation.generated.PointAnnotationOptions
import com.mapbox.maps.plugin.annotation.generated.PolylineAnnotationManager
import com.mapbox.maps.plugin.annotation.generated.PolylineAnnotationOptions
import com.mapbox.maps.plugin.annotation.generated.createPointAnnotationManager
import com.mapbox.maps.plugin.annotation.generated.createPolylineAnnotationManager
import org.json.JSONObject
import java.net.URL
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var mapView: MapView

    // Titik tengah kampus (longitude, latitude)
    private val kampusCenter = Point.fromLngLat(106.8678, -6.17035)

    private var titikRumah: Point? = null
    private var panjangRute = 0f   // meter, diisi setelah rute jalan didapat

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mapView = MapView(
            this,
            MapInitOptions(
                this,
                cameraOptions = CameraOptions.Builder()
                    .center(kampusCenter)
                    .zoom(19.0)
                    .pitch(0.0)
                    .bearing(0.0)
                    .build()
            )
        )
        setContentView(mapView)

        mapView.mapboxMap.loadStyle(Style.STANDARD) {
            tampilkanDataKampus()
        }
    }

    // Jarak garis lurus dua titik (meter)
    private fun jarakMeter(a: Point, b: Point): Float {
        val hasil = FloatArray(1)
        Location.distanceBetween(a.latitude(), a.longitude(), b.latitude(), b.longitude(), hasil)
        return hasil[0]
    }

    private fun formatJarak(meter: Float): String {
        return if (meter >= 1000f) {
            String.format(Locale("id", "ID"), "%.2f km", meter / 1000f)
        } else {
            String.format(Locale("id", "ID"), "%.0f m", meter)
        }
    }

    // Ambil rute lewat jalan dari rumah ke kampus (Mapbox Directions API)
    private fun ambilRuteJalan(asal: Point, garis: PolylineAnnotationManager) {
        val token = getString(R.string.mapbox_access_token)
        val url = "https://api.mapbox.com/directions/v5/mapbox/driving/" +
                "${asal.longitude()},${asal.latitude()};" +
                "${kampusCenter.longitude()},${kampusCenter.latitude()}" +
                "?geometries=geojson&overview=full&access_token=$token"

        Thread {
            try {
                val teks = URL(url).readText()
                val rute = JSONObject(teks).getJSONArray("routes").getJSONObject(0)
                val jarak = rute.getDouble("distance").toFloat()
                val geometri = LineString.fromJson(rute.getJSONObject("geometry").toString())

                runOnUiThread {
                    panjangRute = jarak
                    garis.create(
                        PolylineAnnotationOptions()
                            .withPoints(geometri.coordinates())
                            .withLineColor("#2563EB")
                            .withLineWidth(6.0)
                    )
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Gagal ambil rute: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun tampilkanDataKampus() {
        // 1. Baca GeoJSON dari assets
        val json = assets.open("kampus.geojson").bufferedReader().use { it.readText() }
        val fc = FeatureCollection.fromJson(json)

        // 2. Ikon berbeda per jenis fasilitas
        val ikonParkir = buatIkon(Color.parseColor("#3B82F6"), "P")
        val ikonKantin = buatIkon(Color.parseColor("#F97316"), "K")
        val ikonGedung = buatIkon(Color.parseColor("#EF4444"), "G")
        val ikonMusala = buatIkon(Color.parseColor("#16A34A"), "M")
        val ikonRumah = buatIkon(Color.parseColor("#8B5CF6"), "R")
        val ikonDefault = buatIkon(Color.DKGRAY, "?")

        fun pilihIkon(judul: String, tipe: String): Bitmap {
            val k = "$tipe $judul".lowercase()
            return when {
                "rumah" in k -> ikonRumah
                "parkir" in k -> ikonParkir
                "kantin" in k -> ikonKantin
                "gedung" in k || "kuliah" in k -> ikonGedung
                "masjid" in k || "musala" in k || "mushola" in k -> ikonMusala
                else -> ikonDefault
            }
        }

        fun keterangan(judul: String): String {
            val k = judul.lowercase()
            return when {
                "parkir" in k -> "Area parkir kendaraan kampus"
                "kantin" in k -> "Tempat makan dan minum"
                "gedung a" in k -> "Gedung perkuliahan A"
                "gedung b" in k -> "Gedung perkuliahan B"
                "gedung" in k -> "Gedung perkuliahan"
                "masjid" in k || "musala" in k -> "Tempat ibadah"
                else -> "Fasilitas kampus"
            }
        }

        // 3. Manager (polyline dulu supaya marker tampil di atas garis)
        val garis = mapView.annotations.createPolylineAnnotationManager()
        val titik = mapView.annotations.createPointAnnotationManager()
        val deskripsi = mutableMapOf<String, String>()

        // 4. Gambar tiap feature
        fc.features()?.forEach { f ->
            when (val g = f.geometry()) {
                is LineString -> {
                    val judul = f.getStringProperty("title") ?: ""
                    // Rute rumah diambil otomatis dari Directions API, jadi garis manual dilewati
                    if ("rumah" !in judul.lowercase()) {
                        garis.create(
                            PolylineAnnotationOptions()
                                .withPoints(g.coordinates())
                                .withLineColor("#E11D48")
                                .withLineWidth(6.0)
                        )
                    }
                }
                is Point -> {
                    val judul = f.getStringProperty("title") ?: "Lokasi"
                    val tipe = f.getStringProperty("type") ?: ""
                    val info = f.getStringProperty("desc") ?: keterangan(judul)
                    if ("rumah" in judul.lowercase()) titikRumah = g

                    val marker = titik.create(
                        PointAnnotationOptions()
                            .withPoint(g)
                            .withIconImage(pilihIkon(judul, tipe))
                            .withTextField(judul)
                            .withTextSize(12.0)
                            .withTextOffset(listOf(0.0, 2.0))
                    )
                    deskripsi[marker.id] = info
                }
                else -> {}
            }
        }

        // 5. Jika ada rumah: ambil rute jalan dan tampilkan rumah + kampus sekaligus
        val rumah = titikRumah
        if (rumah != null) {
            ambilRuteJalan(rumah, garis)

            val kamera = mapView.mapboxMap.cameraForCoordinates(
                listOf(rumah, kampusCenter),
                CameraOptions.Builder().build(),
                EdgeInsets(250.0, 120.0, 250.0, 120.0),
                null,
                null
            )
            mapView.mapboxMap.setCamera(kamera)
        }

        // 6. Klik marker: Toast + pindah kamera
        titik.addClickListener(OnPointAnnotationClickListener { a ->
            val judul = a.textField ?: "Lokasi"
            val adalahRumah = "rumah" in judul.lowercase()
            val rumahSekarang = titikRumah

            val info = if (adalahRumah && rumahSekarang != null) {
                val lurus = formatJarak(jarakMeter(rumahSekarang, kampusCenter))
                if (panjangRute > 0f) {
                    "Jarak rute ke kampus: ${formatJarak(panjangRute)}\n(garis lurus: $lurus)"
                } else {
                    "Jarak ke kampus: $lurus (garis lurus)"
                }
            } else {
                deskripsi[a.id] ?: ""
            }
            Toast.makeText(this, "$judul\n$info", Toast.LENGTH_LONG).show()

            mapView.mapboxMap.setCamera(
                CameraOptions.Builder()
                    .center(a.point)
                    .zoom(if (adalahRumah) 17.0 else 19.5)
                    .build()
            )
            true
        })
    }

    // Ikon bulat berwarna dengan satu huruf
    private fun buatIkon(warna: Int, huruf: String): Bitmap {
        val ukuran = 96
        val bmp = Bitmap.createBitmap(ukuran, ukuran, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = ukuran / 2f

        paint.color = Color.WHITE
        canvas.drawCircle(r, r, r, paint)
        paint.color = warna
        canvas.drawCircle(r, r, r - 6f, paint)

        paint.color = Color.WHITE
        paint.textSize = 48f
        paint.isFakeBoldText = true
        paint.textAlign = Paint.Align.CENTER
        val y = r - (paint.descent() + paint.ascent()) / 2
        canvas.drawText(huruf, r, y, paint)
        return bmp
    }
}
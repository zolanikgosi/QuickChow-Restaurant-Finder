package com.example.foodletest.ui
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import com.example.foodletest.MainActivity
import com.example.foodletest.R
import com.example.foodletest.ThemeManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase

class SettingsFragment : Fragment() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference
    private lateinit var spinnerTheme: Spinner
    private lateinit var switchPush: Switch
    private lateinit var seekbarRadius: SeekBar
    private lateinit var tvRadiusValue: TextView
    private lateinit var btnLogout: Button
    private lateinit var spinnerLanguage: Spinner
    private lateinit var tvUserEmail: TextView
    private lateinit var tvUserName: TextView

    // Header and option TextViews
    private lateinit var tvPreferences: TextView
    private lateinit var tvNotifications: TextView
    private lateinit var tvAppLanguage: TextView
    private lateinit var tvAppTheme: TextView
    private lateinit var tvSearchRadius: TextView

    private val themes = listOf(
        "System Default", "Light Mode", "Dark Mode",
        "Retro Orange", "Ocean Blue", "Forest Green",
        "Sunset Pink", "Midnight Purple", "Warm Cream"
    )

    private val languages = listOf("English", "isiZulu", "Afrikaans")

    private val translations = mapOf(
        "English" to mapOf(
            "preferences" to "Preferences",
            "notifications" to "Enable push notifications",
            "app_language" to "App language",
            "app_theme" to "App theme",
            "search_radius" to "Search radius (km)",
            "logout" to "Logout"
        ),
        "isiZulu" to mapOf(
            "preferences" to "Izintandokazi",
            "notifications" to "Vumela izaziso zokushayela",
            "app_language" to "Ulimi lohlelo",
            "app_theme" to "Isitayela sohlelo",
            "search_radius" to "Ububanzi bokusesha (km)",
            "logout" to "Phuma"
        ),
        "Afrikaans" to mapOf(
            "preferences" to "Voorkeure",
            "notifications" to "Skakel stootkennisgewings aan",
            "app_language" to "App-taal",
            "app_theme" to "App-tema",
            "search_radius" to "Soekradius (km)",
            "logout" to "Teken uit"
        )
    )

    private var isThemeSpinnerInitialized = false

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance().reference

        tvUserEmail = view.findViewById(R.id.tvUserEmail)
        tvUserName = view.findViewById(R.id.tvUserName)
        spinnerTheme = view.findViewById(R.id.spinner_theme)
        switchPush = view.findViewById(R.id.switch_push)
        seekbarRadius = view.findViewById(R.id.seekbar_radius)
        tvRadiusValue = view.findViewById(R.id.tvRadiusValue)
        btnLogout = view.findViewById(R.id.btnLogout)
        spinnerLanguage = view.findViewById(R.id.spinner_language)

        // Header & option text views
        tvPreferences = view.findViewById(R.id.tvPreferences)
        tvNotifications = view.findViewById(R.id.tvNotifications)
        tvAppLanguage = view.findViewById(R.id.tvAppLanguage)
        tvAppTheme = view.findViewById(R.id.tvAppTheme)
        tvSearchRadius = view.findViewById(R.id.tvSearchRadius)

        setupThemeSpinner()
        setupLanguageSpinner()
        setupListeners()
        loadUserInfo()
        loadUserSettings()
    }

    private fun setupThemeSpinner() {
        context?.let { ctx ->
            val adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, themes)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spinnerTheme.adapter = adapter
        }

        spinnerTheme.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!isThemeSpinnerInitialized) return
                saveThemePreference(position)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupLanguageSpinner() {
        context?.let { ctx ->
            val adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, languages)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spinnerLanguage.adapter = adapter

            spinnerLanguage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    saveLanguagePreference(languages[position])
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
    }

    private fun setupListeners() {
        btnLogout.setOnClickListener {
            auth.signOut()
            if (!isAdded) return@setOnClickListener
            context?.let { ctx ->
                Toast.makeText(ctx, "Logged out successfully", Toast.LENGTH_SHORT).show()
                startActivity(Intent(ctx, MainActivity::class.java))
                requireActivity().finish()
            }
        }

        switchPush.setOnCheckedChangeListener { _, isChecked ->
            saveNotificationPreference(isChecked)
        }

        seekbarRadius.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                tvRadiusValue.text = "${progress + 1} km"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {
                saveRadiusPreference((sb?.progress ?: 0) + 1)
            }
        })
    }

    private fun loadUserInfo() {
        val user = auth.currentUser
        if (user != null) {
            if (!isAdded) return
            tvUserEmail.text = user.email
            val tempUsername = user.displayName ?: user.email?.split('@')?.first() ?: "Foodie User"
            tvUserName.text = tempUsername

            database.child("users").child(user.uid).get()
                .addOnSuccessListener { snapshot ->
                    if (!isAdded) return@addOnSuccessListener
                    val username = snapshot.child("username").getValue(String::class.java)
                    if (!username.isNullOrEmpty()) {
                        tvUserName.text = username
                    } else {
                        val defaultUsername = user.displayName ?: user.email?.split('@')?.first() ?: "Foodie User"
                        tvUserName.text = defaultUsername
                        database.child("users").child(user.uid).child("username").setValue(defaultUsername)
                            .addOnSuccessListener {
                                Log.d("SettingsFragment", "Default username saved: $defaultUsername")
                            }
                    }
                }
                .addOnFailureListener {
                    if (!isAdded) return@addOnFailureListener
                    tvUserName.text = user.displayName ?: user.email?.split('@')?.first() ?: "Foodie User"
                }
        } else {
            tvUserEmail.text = "Not logged in"
            tvUserName.text = "Guest"
        }
    }

    private fun loadUserSettings() {
        val user = auth.currentUser ?: return
        val settingsRef = database.child("userSettings").child(user.uid)

        settingsRef.get()
            .addOnSuccessListener { snapshot ->
                if (!isAdded) return@addOnSuccessListener
                if (!snapshot.exists()) {
                    settingsRef.setValue(mapOf(
                        "themeIndex" to 0,
                        "notificationsEnabled" to true,
                        "searchRadius" to 5,
                        "language" to "English"
                    ))
                    return@addOnSuccessListener
                }

                val themeIndex = snapshot.child("themeIndex").getValue(Int::class.java) ?: 0
                isThemeSpinnerInitialized = false
                spinnerTheme.setSelection(themeIndex)
                context?.let { ThemeManager.saveThemeIndex(it, themeIndex) }
                context?.let { ThemeManager.applyTheme(it, themeIndex) }
                isThemeSpinnerInitialized = true

                switchPush.isChecked = snapshot.child("notificationsEnabled").getValue(Boolean::class.java) ?: true

                val radius = snapshot.child("searchRadius").getValue(Int::class.java) ?: 5
                seekbarRadius.progress = radius - 1
                tvRadiusValue.text = "$radius km"

                val language = snapshot.child("language").getValue(String::class.java) ?: "English"
                spinnerLanguage.setSelection(languages.indexOf(language).takeIf { it >= 0 } ?: 0)
                updateTextsForLanguage(language)
            }
            .addOnFailureListener { if (!isAdded) return@addOnFailureListener }
    }

    private fun saveThemePreference(themeIndex: Int) {
        val user = auth.currentUser ?: return
        database.child("userSettings").child(user.uid).child("themeIndex").setValue(themeIndex)
        if (!isAdded) return
        context?.let { ctx ->
            ThemeManager.saveThemeIndex(ctx, themeIndex)
            ThemeManager.applyTheme(ctx, themeIndex)
            requireActivity().recreate()
        }
    }

    private fun saveNotificationPreference(enabled: Boolean) {
        val user = auth.currentUser ?: return
        database.child("userSettings").child(user.uid).child("notificationsEnabled").setValue(enabled)
        if (!isAdded) return
        context?.let { ctx ->
            Toast.makeText(ctx, if (enabled) "Push notifications enabled" else "Push notifications disabled", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveRadiusPreference(radius: Int) {
        val user = auth.currentUser ?: return
        database.child("userSettings").child(user.uid).child("searchRadius").setValue(radius)
        if (!isAdded) return
        context?.let { ctx ->
            Toast.makeText(ctx, "Search radius updated to $radius km", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveLanguagePreference(language: String) {
        val user = auth.currentUser ?: return
        database.child("userSettings").child(user.uid).child("language").setValue(language)
        if (!isAdded) return
        context?.let { ctx ->
            Toast.makeText(ctx, "Language set to $language", Toast.LENGTH_SHORT).show()
        }

        updateTextsForLanguage(language)
    }

    private fun updateTextsForLanguage(language: String) {
        val langMap = translations[language] ?: translations["English"]!!
        tvPreferences.text = langMap["preferences"]
        tvNotifications.text = langMap["notifications"]
        tvAppLanguage.text = langMap["app_language"]
        tvAppTheme.text = langMap["app_theme"]
        tvSearchRadius.text = langMap["search_radius"]
        btnLogout.text = langMap["logout"]
    }
}

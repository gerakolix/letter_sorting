package de.briefsortierung.app.match

/**
 * A resident list with the awkward cases a real building throws up: three spellings of the same
 * surname across different rooms, two people sharing a room, a moved-out resident, compound and
 * transliterated names, and pairs that sound identical but are spelled differently.
 */
object TestResidents {

    private var counter = 0

    private fun person(
        room: String,
        last: String,
        first: String,
        variants: String = "",
        movedOut: Boolean = false,
        note: String? = null
    ) = Resident(
        id = "p${counter++}",
        room = room,
        lastName = last,
        firstName = first,
        variants = variants.split(";").map { it.trim() }.filter { it.isNotEmpty() },
        movedOut = movedOut,
        note = note
    )

    val list: List<Resident> = listOf(
        person("1.071", "Müller", "Max", "Mueller; Muller"),
        person("1.071", "Müller", "Elena"),
        person("1.104", "Müller", "Marta"),
        person("2.118", "Muller", "Maxim"),
        person("3.007", "Mueller", "Hanna", movedOut = true, note = "ausgezogen 04.2026"),
        person("1.071", "Nasrallah", "Amina"),
        person("2.014", "Okonkwo", "Chidi"),
        person("3.204", "Haddad", "Amina"),
        person("1.012", "Al Rashid", "Amir", "Alrashid; Al-Rashid"),
        person("1.033", "Meier", "Jonas"),
        person("2.045", "Mayer", "Sofia"),
        person("2.201", "Schmidt", "Lukas"),
        person("3.115", "Schmitt", "Petra"),
        person("1.088", "Nguyen", "Thi Hoa"),
        person("2.077", "Okafor", "Blessing"),
        person("3.019", "Ivanov", "Dmitri", "Iwanow"),
        person("1.140", "Kowalski", "Piotr"),
        person("2.155", "Yilmaz", "Emre"),
        person("3.061", "Demir", "Fatma"),
        person("1.203", "Abdullahi", "Yusuf"),
        person("2.099", "Hassan", "Mohammed", "Muhammad; Mohamed"),
        person("3.088", "Hussein", "Mahmoud"),
        person("1.055", "Petrov", "Elena"),
        person("2.166", "Novak", "Jana"),
        person("3.142", "Weber", "Thomas"),
        person("1.177", "Fischer", "Anna-Maria"),
        person("2.188", "Becker", "Sebastian"),
        person("3.199", "Hoffmann", "Julia"),
        person("1.211", "Schneider", "Michael"),
        person("2.222", "Wagner", "Klara"),
        person("3.233", "Braun", "Felix"),
        person("1.244", "Keller", "Lena"),
        person("2.255", "Vogel", "Nina"),
        person("3.266", "Zimmermann", "Paul"),
        person("1.277", "Krüger", "Sven", "Krueger"),
        person("2.288", "Lange", "Maria"),
        person("3.299", "Werner", "Leon"),
        person("1.301", "Sow", "Aminata"),
        person("2.312", "Diallo", "Ibrahima"),
        person("3.323", "Traoré", "Fatoumata"),
        person("1.334", "Ahmadi", "Nasir"),
        person("2.341", "Bergmann", "Ute"),
        person("3.352", "Hofmann", "Erik")
    )

    val index: ResidentIndex by lazy { ResidentIndex(list) }

    fun envelope(name: String, street: String = "Ahornweg 14", city: String = "50667 Köln"): String =
        listOf(name, street, city).joinToString("\n")
}

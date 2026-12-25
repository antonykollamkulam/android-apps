package app.sightline.core.flight

import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind

data class Airport(
    val iata: String,
    val name: String,
    val city: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    val elevationM: Double,
)

/**
 * Curated 100% offline database of major Indian & global airports, cities, and iconic
 * high-altitude mountain ranges / landmarks so Sightline Flight Mode works out-of-the-box
 * in Airplane Mode with zero internet connection!
 */
object WorldAviationCatalog {

    val airports: List<Airport> = listOf(
        // India (comprehensive Kerala + major hubs)
        Airport("COK", "Cochin International", "Kochi", "India", 10.1520, 76.4019, 9.0),
        Airport("TRV", "Thiruvananthapuram Intl", "Trivandrum", "India", 8.4821, 76.9201, 4.0),
        Airport("CCJ", "Calicut International", "Kozhikode", "India", 11.1368, 75.9553, 104.0),
        Airport("CNN", "Kannur International", "Kannur", "India", 11.9186, 75.5472, 101.0),
        Airport("BLR", "Kempegowda International", "Bengaluru", "India", 13.1986, 77.7066, 915.0),
        Airport("MAA", "Chennai International", "Chennai", "India", 12.9941, 80.1709, 16.0),
        Airport("BOM", "Chhatrapati Shivaji Maharaj", "Mumbai", "India", 19.0896, 72.8656, 12.0),
        Airport("DEL", "Indira Gandhi International", "New Delhi", "India", 28.5562, 77.1000, 237.0),
        Airport("HYD", "Rajiv Gandhi International", "Hyderabad", "India", 17.2403, 78.4294, 617.0),
        Airport("GOI", "Dabolim Airport", "Goa", "India", 15.3808, 73.8314, 56.0),
        Airport("GOX", "Manohar International", "Mopa, Goa", "India", 15.7311, 73.8682, 160.0),
        Airport("CCU", "Netaji Subhas Chandra Bose", "Kolkata", "India", 22.6547, 88.4467, 5.0),
        Airport("AMD", "Sardar Vallabhbhai Patel", "Ahmedabad", "India", 23.0772, 72.6347, 58.0),
        Airport("PNQ", "Pune Airport", "Pune", "India", 18.5822, 73.9197, 592.0),
        Airport("CJB", "Coimbatore International", "Coimbatore", "India", 11.0300, 77.0434, 404.0),
        Airport("IXM", "Madurai Airport", "Madurai", "India", 9.8345, 78.0934, 140.0),
        Airport("IXE", "Mangalore International", "Mangaluru", "India", 12.9613, 74.8901, 103.0),
        Airport("TRZ", "Tiruchirappalli Intl", "Trichy", "India", 10.7654, 78.7097, 88.0),
        Airport("JAI", "Jaipur International", "Jaipur", "India", 26.8242, 75.8122, 385.0),
        Airport("LKO", "Chaudhary Charan Singh", "Lucknow", "India", 26.7606, 80.8893, 125.0),
        Airport("SXR", "Sheikh ul-Alam Intl", "Srinagar", "India", 33.9871, 74.7743, 1655.0),
        Airport("IXL", "Kushok Bakula Rimpochee", "Leh", "India", 34.1359, 77.5465, 3256.0),
        Airport("IXB", "Bagdogra Airport", "Siliguri", "India", 26.6812, 88.3286, 126.0),
        Airport("GAU", "Lokpriya Gopinath Bordoloi", "Guwahati", "India", 26.1061, 91.5859, 49.0),
        Airport("IXZ", "Veer Savarkar International", "Port Blair", "India", 11.6412, 92.7297, 4.0),
        Airport("AGX", "Agatti Island Airport", "Lakshadweep", "India", 10.8237, 72.1760, 4.0),

        // Middle East & South Asia
        Airport("DXB", "Dubai International", "Dubai", "UAE", 25.2532, 55.3657, 19.0),
        Airport("AUH", "Zayed International", "Abu Dhabi", "UAE", 24.4330, 54.6511, 27.0),
        Airport("SHJ", "Sharjah International", "Sharjah", "UAE", 25.3286, 55.5172, 34.0),
        Airport("DOH", "Hamad International", "Doha", "Qatar", 25.2731, 51.6081, 4.0),
        Airport("MCT", "Muscat International", "Muscat", "Oman", 23.5933, 58.2844, 15.0),
        Airport("RUH", "King Khalid International", "Riyadh", "Saudi Arabia", 24.9576, 46.6988, 625.0),
        Airport("JED", "King Abdulaziz International", "Jeddah", "Saudi Arabia", 21.6796, 39.1565, 15.0),
        Airport("KWI", "Kuwait International", "Kuwait City", "Kuwait", 29.2266, 47.9689, 63.0),
        Airport("BAH", "Bahrain International", "Manama", "Bahrain", 26.2708, 50.6336, 2.0),
        Airport("CMB", "Bandaranaike International", "Colombo", "Sri Lanka", 7.1808, 79.8841, 8.0),
        Airport("MLE", "Velana International", "Malé", "Maldives", 4.1918, 73.5291, 2.0),
        Airport("KTM", "Tribhuvan International", "Kathmandu", "Nepal", 27.6966, 85.3591, 1338.0),

        // Southeast & East Asia
        Airport("SIN", "Singapore Changi", "Singapore", "Singapore", 1.3644, 103.9915, 7.0),
        Airport("KUL", "Kuala Lumpur International", "Kuala Lumpur", "Malaysia", 2.7456, 101.7099, 21.0),
        Airport("BKK", "Suvarnabhumi Airport", "Bangkok", "Thailand", 13.6900, 100.7501, 2.0),
        Airport("HKG", "Hong Kong International", "Hong Kong", "China", 22.3080, 113.9185, 9.0),
        Airport("NRT", "Narita International", "Tokyo", "Japan", 35.7720, 140.3929, 43.0),
        Airport("HND", "Haneda Airport", "Tokyo", "Japan", 35.5494, 139.7798, 11.0),
        Airport("ICN", "Incheon International", "Seoul", "South Korea", 37.4602, 126.4407, 7.0),
        Airport("DPS", "Ngurah Rai International", "Bali", "Indonesia", -8.7482, 115.1672, 4.0),

        // Europe
        Airport("LHR", "Heathrow Airport", "London", "UK", 51.4700, -0.4543, 25.0),
        Airport("LGW", "Gatwick Airport", "London", "UK", 51.1537, -0.1821, 62.0),
        Airport("CDG", "Charles de Gaulle", "Paris", "France", 49.0097, 2.5479, 119.0),
        Airport("FRA", "Frankfurt Airport", "Frankfurt", "Germany", 50.0379, 8.5622, 111.0),
        Airport("MUC", "Munich Airport", "Munich", "Germany", 48.3537, 11.7750, 453.0),
        Airport("AMS", "Amsterdam Schiphol", "Amsterdam", "Netherlands", 52.3105, 4.7683, -3.0),
        Airport("ZRH", "Zurich Airport", "Zurich", "Switzerland", 47.4647, 8.5492, 432.0),
        Airport("GVA", "Geneva Airport", "Geneva", "Switzerland", 46.2381, 6.1089, 430.0),
        Airport("FCO", "Leonardo da Vinci Fiumicino", "Rome", "Italy", 41.8003, 12.2389, 5.0),
        Airport("MXP", "Milan Malpensa", "Milan", "Italy", 45.6306, 8.7281, 234.0),
        Airport("IST", "Istanbul Airport", "Istanbul", "Turkey", 41.2753, 28.7519, 99.0),
        Airport("MAD", "Adolfo Suárez Madrid-Barajas", "Madrid", "Spain", 40.4983, -3.5676, 610.0),

        // North America & Oceania
        Airport("JFK", "John F. Kennedy Intl", "New York", "USA", 40.6413, -73.7781, 4.0),
        Airport("EWR", "Newark Liberty Intl", "Newark", "USA", 40.6895, -74.1745, 5.0),
        Airport("SFO", "San Francisco International", "San Francisco", "USA", 37.6213, -122.3790, 4.0),
        Airport("LAX", "Los Angeles International", "Los Angeles", "USA", 33.9416, -118.4085, 38.0),
        Airport("ORD", "O'Hare International", "Chicago", "USA", 41.9742, -87.9073, 204.0),
        Airport("SEA", "Seattle-Tacoma Intl", "Seattle", "USA", 47.4502, -122.3088, 132.0),
        Airport("YYZ", "Toronto Pearson Intl", "Toronto", "Canada", 43.6777, -79.6248, 173.0),
        Airport("SYD", "Sydney Kingsford Smith", "Sydney", "Australia", -33.9399, 151.1753, 6.0),
        Airport("MEL", "Melbourne Airport", "Melbourne", "Australia", -37.6690, 144.8410, 132.0),
        Airport("AKL", "Auckland Airport", "Auckland", "New Zealand", -37.0082, 174.7850, 7.0),
    )

    /**
     * Iconic high-altitude visible landmarks (peaks, coastlines, cities, islands, dams)
     * recognizable from 35,000 ft!
     */
    val aerialLandmarks: List<IndexedPlace> = listOf(
        // Western Ghats & South India
        IndexedPlace("air-anamudi", "Anamudi", "Highest Peak in Western Ghats · Kerala", 10.1695, 77.0604, 2695.0, PlaceKind.PEAK, "flight", prominenceM = 2479.0),
        IndexedPlace("air-doddabetta", "Doddabetta", "Nilgiri Hills Peak · Tamil Nadu", 11.4008, 76.7358, 2637.0, PlaceKind.PEAK, "flight", prominenceM = 2256.0),
        IndexedPlace("air-agasthya", "Agasthyamala", "Western Ghats Peak · Kerala", 8.6181, 77.2464, 1868.0, PlaceKind.PEAK, "flight", prominenceM = 1200.0),
        IndexedPlace("air-mullayanagiri", "Mullayanagiri", "Highest Peak in Karnataka", 13.3909, 75.7213, 1930.0, PlaceKind.PEAK, "flight", prominenceM = 1100.0),
        IndexedPlace("air-vembanad", "Vembanad Lake", "Backwaters · Kerala", 9.5979, 76.4044, 1.0, PlaceKind.WATER, "flight"),
        IndexedPlace("air-idukki", "Idukki Reservoir", "Arch Dam & Lake · Kerala", 9.8435, 76.9762, 730.0, PlaceKind.WATER, "flight"),
        IndexedPlace("air-munnar", "Munnar", "Hill Station · Western Ghats", 10.0889, 77.0595, 1532.0, PlaceKind.PLACE, "flight"),
        IndexedPlace("air-kottayam", "Kottayam", "City · Kerala", 9.5916, 76.5222, 10.0, PlaceKind.PLACE, "flight"),
        IndexedPlace("air-thrissur", "Thrissur", "City · Kerala", 10.5276, 76.2144, 20.0, PlaceKind.PLACE, "flight"),
        IndexedPlace("air-kanyakumari", "Kanyakumari", "Southern Tip of India", 8.0883, 77.5385, 10.0, PlaceKind.VIEWPOINT, "flight"),
        IndexedPlace("air-mysuru", "Mysuru", "City · Karnataka", 12.2958, 76.6394, 763.0, PlaceKind.PLACE, "flight"),
        IndexedPlace("air-ooty", "Ooty (Udhagamandalam)", "Nilgiris · Tamil Nadu", 11.4102, 76.6950, 2240.0, PlaceKind.PLACE, "flight"),
        IndexedPlace("air-adamspeak", "Adam's Peak (Sri Pada)", "Sacred Mountain · Sri Lanka", 6.8096, 80.4994, 2243.0, PlaceKind.PEAK, "flight", prominenceM = 1500.0),
        IndexedPlace("air-palkstrait", "Rameswaram & Adam's Bridge", "Island Chain · Palk Strait", 9.2876, 79.3129, 5.0, PlaceKind.VIEWPOINT, "flight"),
        IndexedPlace("air-lakshadweep", "Kavaratti (Lakshadweep)", "Coral Atoll · Arabian Sea", 10.5667, 72.6417, 2.0, PlaceKind.VIEWPOINT, "flight"),

        // Himalayas & North India
        IndexedPlace("air-everest", "Mount Everest", "Highest Peak on Earth · Himalayas", 27.9881, 86.9250, 8849.0, PlaceKind.PEAK, "flight", prominenceM = 8849.0),
        IndexedPlace("air-kanchenjunga", "Kangchenjunga", "3rd Highest Peak · Sikkim/Nepal", 27.7025, 88.1475, 8586.0, PlaceKind.PEAK, "flight", prominenceM = 3922.0),
        IndexedPlace("air-nanda", "Nanda Devi", "Garhwal Himalayas · Uttarakhand", 30.3753, 79.9708, 7816.0, PlaceKind.PEAK, "flight", prominenceM = 3139.0),
        IndexedPlace("air-k2", "K2 (Mount Godwin-Austen)", "Karakoram Range", 35.8800, 76.5151, 8611.0, PlaceKind.PEAK, "flight", prominenceM = 4020.0),
        IndexedPlace("air-nangaparbat", "Nanga Parbat", "Western Himalayas", 35.2375, 74.5892, 8126.0, PlaceKind.PEAK, "flight", prominenceM = 4608.0),
        IndexedPlace("air-annapurna", "Annapurna I", "Himalayas · Nepal", 28.5961, 83.8203, 8091.0, PlaceKind.PEAK, "flight", prominenceM = 2984.0),
        IndexedPlace("air-pangong", "Pangong Tso", "High-Altitude Himalayan Lake · Ladakh", 33.7595, 78.6674, 4225.0, PlaceKind.WATER, "flight"),
        IndexedPlace("air-taj", "Agra (Taj Mahal)", "Yamuna River · India", 27.1751, 78.0421, 171.0, PlaceKind.PLACE, "flight"),
        IndexedPlace("air-varanasi", "Varanasi (Ganges)", "River Bend · India", 25.3176, 82.9739, 81.0, PlaceKind.PLACE, "flight"),
        IndexedPlace("air-rann", "Great Rann of Kutch", "White Salt Desert · Gujarat", 24.0454, 70.1456, 15.0, PlaceKind.VIEWPOINT, "flight"),

        // Middle East / Arabian Sea corridor (COK <-> DXB / Europe!)
        IndexedPlace("air-jebelshams", "Jebel Shams", "Highest Peak in Oman · Al Hajar", 23.2375, 57.2638, 3009.0, PlaceKind.PEAK, "flight", prominenceM = 2800.0),
        IndexedPlace("air-jebeljais", "Jebel Jais", "Hajar Mountains · UAE/Oman", 25.9436, 56.1842, 1934.0, PlaceKind.PEAK, "flight", prominenceM = 1200.0),
        IndexedPlace("air-hormuz", "Strait of Hormuz", "Persian Gulf Entrance", 26.5667, 56.2500, 0.0, PlaceKind.WATER, "flight"),
        IndexedPlace("air-palmjumeirah", "Palm Jumeirah & Burj Khalifa", "Dubai Coastline · UAE", 25.1124, 55.1390, 10.0, PlaceKind.VIEWPOINT, "flight"),
        IndexedPlace("air-damavand", "Mount Damavand", "Volcano · Alborz, Iran", 35.9519, 52.1096, 5610.0, PlaceKind.PEAK, "flight", prominenceM = 4667.0),
        IndexedPlace("air-ararat", "Mount Ararat", "Volcano · Eastern Turkey", 39.7019, 44.2978, 5137.0, PlaceKind.PEAK, "flight", prominenceM = 3611.0),
        IndexedPlace("air-elbrus", "Mount Elbrus", "Highest Peak in Europe · Caucasus", 43.3499, 42.4453, 5642.0, PlaceKind.PEAK, "flight", prominenceM = 4741.0),

        // Europe, Americas & Pacific Icons
        IndexedPlace("air-montblanc", "Mont Blanc", "Highest Peak in the Alps", 45.8326, 6.8652, 4808.0, PlaceKind.PEAK, "flight", prominenceM = 4695.0),
        IndexedPlace("air-matterhorn", "Matterhorn", "Pennine Alps · Switzerland/Italy", 45.9766, 7.6586, 4478.0, PlaceKind.PEAK, "flight", prominenceM = 1042.0),
        IndexedPlace("air-etna", "Mount Etna", "Active Volcano · Sicily", 37.7510, 14.9934, 3357.0, PlaceKind.PEAK, "flight", prominenceM = 3357.0),
        IndexedPlace("air-fuji", "Mount Fuji", "Stratovolcano · Japan", 35.3606, 138.7274, 3776.0, PlaceKind.PEAK, "flight", prominenceM = 3776.0),
        IndexedPlace("air-rainier", "Mount Rainier", "Cascade Range · Washington", 46.8523, -121.7603, 4392.0, PlaceKind.PEAK, "flight", prominenceM = 4037.0),
        IndexedPlace("air-denali", "Denali", "Highest Peak in North America", 63.0692, -151.0070, 6190.0, PlaceKind.PEAK, "flight", prominenceM = 6144.0),
        IndexedPlace("air-grandcanyon", "Grand Canyon", "Colorado River · Arizona", 36.1069, -112.1129, 2100.0, PlaceKind.VIEWPOINT, "flight"),
        IndexedPlace("air-kilimanjaro", "Mount Kilimanjaro", "Highest Peak in Africa", -3.0674, 37.3556, 5895.0, PlaceKind.PEAK, "flight", prominenceM = 5885.0),
    )

    /** Convert airports to [IndexedPlace] so major airports also appear out the airplane window! */
    val airportPlaces: List<IndexedPlace> by lazy {
        airports.map { a ->
            IndexedPlace(
                id = "apt-${a.iata}",
                name = "${a.city} (${a.iata})",
                subtitle = "${a.name} · ${a.country}",
                latitude = a.latitude,
                longitude = a.longitude,
                elevationM = a.elevationM,
                kind = PlaceKind.PLACE,
                source = "airport",
            )
        }
    }

    fun searchAirports(query: String): List<Airport> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return airports.take(15)
        return airports
            .filter {
                it.iata.lowercase().contains(q) ||
                    it.city.lowercase().contains(q) ||
                    it.name.lowercase().contains(q) ||
                    it.country.lowercase().contains(q)
            }
            .sortedByDescending {
                when {
                    it.iata.lowercase() == q -> 100
                    it.iata.lowercase().startsWith(q) -> 80
                    it.city.lowercase().startsWith(q) -> 60
                    else -> 20
                }
            }
            .take(12)
    }

    fun byIata(iata: String): Airport? = airports.firstOrNull { it.iata.equals(iata, ignoreCase = true) }
}

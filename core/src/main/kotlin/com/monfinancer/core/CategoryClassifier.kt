package com.monfinancer.core

import kotlin.math.exp
import kotlin.math.ln

data class CategoryGuess(val category: Category, val confidence: Double)

/** Multinomial naive Bayes over words and letter triples. Learns from each correction, on the phone. */
class CategoryClassifier(corrections: List<Pair<String, Category>> = emptyList()) {
    private val counts = HashMap<Category, HashMap<String, Double>>()
    private val totals = HashMap<Category, Double>()
    private val priors = HashMap<Category, Double>()
    private val vocabulary = HashSet<String>()
    private val exact = HashMap<String, Category>()

    init {
        SEEDS.forEach { (category, words) -> words.split(',').forEach { train(it.trim(), category, 1.0) } }
        corrections.forEach { (merchant, category) -> learn(merchant, category) }
    }

    fun learn(merchant: String, category: Category) {
        val key = MerchantText.normalize(merchant)
        if (key.isEmpty()) return
        exact[key] = category
        train(merchant, category, 3.0)
    }

    fun guess(merchant: String): CategoryGuess {
        val key = MerchantText.normalize(merchant)
        exact[key]?.let { return CategoryGuess(it, 0.99) }
        val features = features(merchant)
        val known = features.filter { it in vocabulary }
        if (known.isEmpty()) return CategoryGuess(Category.OTHER, 0.0)
        val allPriors = priors.values.sum()
        val logs = counts.keys.associateWith { c ->
            ln(priors.getValue(c) / allPriors) + known.sumOf { f ->
                ln(((counts.getValue(c)[f] ?: 0.0) + SMOOTHING) / (totals.getValue(c) + SMOOTHING * vocabulary.size))
            }
        }
        val best = logs.maxBy { it.value }
        val posterior = 1 / logs.values.sumOf { exp(it - best.value) }
        // Scale by how much of the name was recognised, so one shared triple is not a confident guess.
        val confidence = posterior * known.size / features.size
        return if (confidence < 0.35) CategoryGuess(Category.OTHER, confidence) else CategoryGuess(best.key, confidence)
    }

    private fun train(text: String, category: Category, weight: Double) {
        val bag = counts.getOrPut(category) { HashMap() }
        for (f in features(text)) {
            vocabulary += f
            bag.merge(f, weight, Double::plus)
            totals.merge(category, weight, Double::plus)
        }
        priors.merge(category, weight, Double::plus)
    }

    private fun features(text: String): List<String> = MerchantText.normalize(text).split(' ')
        .filter { it.isNotEmpty() }
        .flatMap { word -> listOf("=$word", "=$word") + " $word ".windowed(3) }

    private companion object {
        const val SMOOTHING = 0.1
        val SEEDS = mapOf(
            Category.GROCERIES to "mart,supermarket,swalayan,minimarket,market,pasar,grocery,sembako,sayur,buah,fresh,indomaret,alfamart,superindo,hypermart,warung sembako",
            Category.DINING to "kopi,coffee,cafe,kafe,resto,restaurant,rumah makan,warung makan,warung,warteg,bakso,mie,nasi,ayam,sate,padang,bakery,roti,pizza,burger,food,gofood,grabfood,shopeefood,kedai,dapur,catering,martabak,seafood,kitchen",
            Category.TRANSPORT to "gojek,goride,gocar,grab,taxi,taksi,bensin,spbu,pertamina,shell,parkir,parking,toll,tol,kereta,kai,krl,mrt,lrt,transjakarta,bus,travel,emoney,tiket,bengkel,garuda,lion air",
            Category.BILLS to "pln,listrik,token listrik,pdam,air minum,internet,wifi,indihome,telkomsel,pulsa,paket data,xl axiata,indosat,smartfren,bpjs,asuransi,insurance,iuran,pajak,phone,electricity,water",
            Category.HOUSING to "kos,kost,kontrakan,sewa,rent,apartemen,apartment,kpr,ipl,furniture,bangunan",
            Category.HEALTH to "apotek,apotik,pharmacy,farma,klinik,clinic,rumah sakit,hospital,dokter,dental,gigi,laboratorium,optik,kimia farma",
            Category.EDUCATION to "sekolah,school,universitas,university,kampus,spp,kursus,course,buku,gramedia,les,bimbel,tuition",
            Category.SHOPPING to "tokopedia,shopee,lazada,blibli,bukalapak,mall,fashion,baju,sepatu,uniqlo,electronic,elektronik,gadget,department",
            Category.FUN to "bioskop,cinema,cgv,xxi,netflix,spotify,youtube,steam,game,gym,fitness,karaoke,wisata,hotel,concert,music,streaming,hobby",
            Category.SAVINGS to "tabungan,deposito,reksa dana,investasi,investment,bibit,saham",
            Category.INCOME to "gaji,salary,payroll,bonus,thr"
        )
    }
}

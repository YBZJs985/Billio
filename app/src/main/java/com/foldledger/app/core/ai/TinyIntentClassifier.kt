package com.foldledger.app.core.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.exp

internal enum class IntentClass { BOOKKEEP, QUERY, DEBT_OR_SUB, CHITCHAT, UNKNOWN }

internal data class Prediction(val label: IntentClass, val confidence: Double, val probabilities: List<Double>)

/** Feature contract shared with scripts/train_intent_classifier.py. Never authorizes a write. */
internal class TinyIntentClassifier(json: String) {
    @Serializable private data class Model(
        val version: Int, val labels: List<String>, val weights: Map<String, DoubleArray>,
        val bias: DoubleArray, val num: String, val date: String, val tokens: Map<String,List<String>>
    )
    private val model = Json.decodeFromString<Model>(json)
    private val number = Regex(model.num)
    private val date = Regex(model.date)
    private val space = Regex("\\s+")
    private val endings = listOf("#","#块","#元","#毛","#角","#元钱")
    init {
        require(model.version == 1 && model.labels == IntentClass.entries.map { it.name })
        require(model.bias.size == 5 && model.weights.values.all { it.size == 5 })
    }
    /** A short-length feature alone is not evidence for an unfamiliar interjection. */
    fun hasLexicalEvidence(text:String):Boolean {
        val letters=text.lowercase().filter(Char::isLetter)
        return letters.isNotEmpty() && letters.count { it.toString() in model.weights }*4 >= letters.length*3
    }
    fun predict(text: String): Prediction {
        val s = text.lowercase().replace(space,"").replace(number,"#")
        val keys = HashSet<String>()
        for (n in 1..3) for (i in 0..s.length-n) keys.add(s.substring(i,i+n))
        for ((name,words) in model.tokens) if (words.any(s::contains)) keys.add("@"+name)
        if ('#' in s) keys.add("@num")
        if (endings.any(s::endsWith)) keys.add("@cost")
        if (s.codePointCount(0,s.length)<=4) keys.add("@short")
        if (s.codePointCount(0,s.length)>=12) keys.add("@long")
        if (date.containsMatchIn(text)) keys.add("@date")
        val scores = model.bias.copyOf()
        for (feature in keys) {
            val row = model.weights[feature] ?: continue
            for (i in scores.indices) scores[i] += row[i]
        }
        val top = scores.indices.maxBy { scores[it] }
        val peak = scores[top]
        val values = scores.map { exp(it - peak) }
        val sum = values.sum()
        return Prediction(IntentClass.entries[top], 1.0/sum, values.map { it/sum })
    }
}

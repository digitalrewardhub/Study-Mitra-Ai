package com.example.data.ai

import com.example.data.model.BackgroundTheme
import com.example.data.model.SlideType
import com.example.data.model.ValidationStatus
import com.example.data.model.VideoLanguage
import com.example.data.model.VideoSlide

data class ParsedValidationSummary(
    val slides: List<VideoSlide>,
    val totalQuestions: Int,
    val validCount: Int,
    val duplicateCount: Int,
    val missingOptionsCount: Int,
    val ambiguousCount: Int
) {
    val needsReviewCount: Int
        get() = duplicateCount + missingOptionsCount + ambiguousCount
}

object QuestionParserAndValidator {

    private val QUESTION_START_REGEX = Regex(
        pattern = "^(?:Q(?:uestion)?\\s*\\d+\\s*[:.\\-)]|प्र\\.?\\s*\\d+\\s*[:.\\-)]|\\d{1,3}\\s*[.)])\\s*(.+)$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val OPTION_A_REGEX = Regex("^(?:\\(?[Aa]\\)?[.)\\s:]|क[.)\\s:])\\s*(.+)$")
    private val OPTION_B_REGEX = Regex("^(?:\\(?[Bb]\\)?[.)\\s:]|ख[.)\\s:])\\s*(.+)$")
    private val OPTION_C_REGEX = Regex("^(?:\\(?[Cc]\\)?[.)\\s:]|ग[.)\\s:])\\s*(.+)$")
    private val OPTION_D_REGEX = Regex("^(?:\\(?[Dd]\\)?[.)\\s:]|घ[.)\\s:])\\s*(.+)$")
    private val ANSWER_REGEX = Regex(
        pattern = "^(?:Correct\\s*Answer|Answer|Ans|उत्तर|सही\\s*उत्तर)\\s*[:\\-]?\\s*\\(?([A-Da-dकखगघ])\\)?(?:[.)\\s\\-].*)?$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val EXPLANATION_REGEX = Regex(
        pattern = "^(?:Explanation|Exp|Note|व्याख्या|स्पष्टीकरण)\\s*[:\\-]\\s*(.+)$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private fun mapOptionLetter(raw: String): String = when (raw.uppercase()) {
        "A", "क" -> "A"
        "B", "ख" -> "B"
        "C", "ग" -> "C"
        "D", "घ" -> "D"
        else -> ""
    }

    /**
     * Parses bulk pasted MCQs (1 to 200+) enforcing STRICT ONE QUESTION = ONE SLIDE.
     * Never combines two questions onto the same slide and never silently invents missing answers.
     */
    fun parseAndValidateBulkMcqs(
        rawText: String,
        thinkingTimerSec: Int = 4,
        pauseBetweenQuestionsSec: Int = 4,
        backgroundTheme: BackgroundTheme = BackgroundTheme.NAVY_GRID,
        language: VideoLanguage = VideoLanguage.BILINGUAL
    ): ParsedValidationSummary {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val parsedItems = mutableListOf<MutableMcqDraft>()
        var current: MutableMcqDraft? = null

        for (line in lines) {
            val qMatch = QUESTION_START_REGEX.matchEntire(line)
            if (qMatch != null) {
                current?.let { parsedItems.add(it) }
                current = MutableMcqDraft(questionText = qMatch.groupValues[1].trim())
                continue
            }

            if (current == null) {
                // Start a question block even if numbering was omitted
                current = MutableMcqDraft(questionText = line)
                continue
            }

            OPTION_A_REGEX.matchEntire(line)?.let {
                current.optionA = it.groupValues[1].trim()
                return@let
            } ?: OPTION_B_REGEX.matchEntire(line)?.let {
                current.optionB = it.groupValues[1].trim()
                return@let
            } ?: OPTION_C_REGEX.matchEntire(line)?.let {
                current.optionC = it.groupValues[1].trim()
                return@let
            } ?: OPTION_D_REGEX.matchEntire(line)?.let {
                current.optionD = it.groupValues[1].trim()
                return@let
            } ?: ANSWER_REGEX.matchEntire(line)?.let {
                current.correctOption = mapOptionLetter(it.groupValues[1])
                return@let
            } ?: EXPLANATION_REGEX.matchEntire(line)?.let {
                current.explanation = it.groupValues[1].trim()
                return@let
            } ?: run {
                // Append continuation text to question if options haven't started yet, or to explanation
                if (current.optionA.isBlank() && current.correctOption.isBlank()) {
                    current.questionText = "${current.questionText} $line".trim()
                } else if (current.explanation.isNotBlank()) {
                    current.explanation = "${current.explanation} $line".trim()
                }
            }
        }
        current?.let { parsedItems.add(it) }

        return validateSlideList(
            drafts = parsedItems,
            thinkingTimerSec = thinkingTimerSec,
            pauseBetweenQuestionsSec = pauseBetweenQuestionsSec,
            backgroundTheme = backgroundTheme,
            language = language
        )
    }

    private fun validateSlideList(
        drafts: List<MutableMcqDraft>,
        thinkingTimerSec: Int,
        pauseBetweenQuestionsSec: Int,
        backgroundTheme: BackgroundTheme,
        language: VideoLanguage
    ): ParsedValidationSummary {
        val seenNormalized = HashSet<String>()
        var validCount = 0
        var duplicateCount = 0
        var missingOptionsCount = 0
        var ambiguousCount = 0

        val slides = drafts.mapIndexed { idx, item ->
            val qNum = idx + 1
            val normalizedQ = item.questionText.lowercase()
                .replace(Regex("[^a-z0-9\\u0900-\\u097F\\s]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()

            val isDuplicate = normalizedQ.isNotEmpty() && !seenNormalized.add(normalizedQ)
            val missingOptions = listOf(item.optionA, item.optionB, item.optionC, item.optionD).any { it.isBlank() }
            val hasAmbiguousAnswer = item.correctOption !in listOf("A", "B", "C", "D")

            val (status, note) = when {
                isDuplicate -> {
                    duplicateCount++
                    ValidationStatus.DUPLICATE to "Duplicate question detected. Review or remove."
                }
                missingOptions -> {
                    missingOptionsCount++
                    ValidationStatus.MISSING_OPTIONS to "One or more options (A–D) are missing."
                }
                hasAmbiguousAnswer -> {
                    ambiguousCount++
                    ValidationStatus.AMBIGUOUS to "Correct answer not specified or ambiguous. Review required."
                }
                else -> {
                    validCount++
                    ValidationStatus.VALID to "Verified 1-question slide"
                }
            }

            val answerText = when (item.correctOption) {
                "A" -> "A. ${item.optionA}"
                "B" -> "B. ${item.optionB}"
                "C" -> "C. ${item.optionC}"
                "D" -> "D. ${item.optionD}"
                else -> "Pending Review"
            }

            val narration = buildString {
                if (language == VideoLanguage.HI) {
                    append("प्रश्न $qNum: ${item.questionText}. ")
                    append("विकल्प A: ${item.optionA}. विकल्प B: ${item.optionB}. विकल्प C: ${item.optionC}. विकल्प D: ${item.optionD}. ")
                    if (item.correctOption.isNotBlank()) {
                        append("सही उत्तर है $answerText. ")
                    }
                    if (item.explanation.isNotBlank()) {
                        append(item.explanation)
                    }
                } else {
                    append("Question $qNum: ${item.questionText}. ")
                    append("Option A: ${item.optionA}. Option B: ${item.optionB}. Option C: ${item.optionC}. Option D: ${item.optionD}. ")
                    if (item.correctOption.isNotBlank()) {
                        append("Correct answer is $answerText. ")
                    }
                    if (item.explanation.isNotBlank()) {
                        append(item.explanation)
                    }
                }
            }.trim()

            val slideDuration = (thinkingTimerSec + pauseBetweenQuestionsSec + 6).coerceIn(8, 30)

            VideoSlide(
                orderIndex = idx.toLong(),
                slideType = SlideType.QUESTION.name,
                questionNumber = qNum.toLong(),
                title = item.questionText.take(1000),
                optionA = item.optionA.take(400),
                optionB = item.optionB.take(400),
                optionC = item.optionC.take(400),
                optionD = item.optionD.take(400),
                correctOption = item.correctOption,
                explanation = item.explanation.take(1200).ifBlank { null },
                narrationText = narration.take(2500),
                subtitleText = item.questionText.take(300),
                thinkingTimerSec = thinkingTimerSec.toLong(),
                durationSec = slideDuration.toLong(),
                validationStatus = status.name,
                validationNote = note,
                backgroundStyle = backgroundTheme.name,
                graphicTag = "mcq_badge"
            )
        }

        return ParsedValidationSummary(
            slides = slides,
            totalQuestions = slides.size,
            validCount = validCount,
            duplicateCount = duplicateCount,
            missingOptionsCount = missingOptionsCount,
            ambiguousCount = ambiguousCount
        )
    }

    fun revalidateExistingSlides(slides: List<VideoSlide>): ParsedValidationSummary {
        val seen = HashSet<String>()
        var validCount = 0
        var duplicateCount = 0
        var missingOptionsCount = 0
        var ambiguousCount = 0
        var qCounter = 0

        val updated = slides.mapIndexed { index, slide ->
            if (slide.slideTypeEnum != SlideType.QUESTION) {
                slide.copy(orderIndex = index.toLong(), questionNumber = 0L, validationStatus = ValidationStatus.VALID.name)
            } else {
                qCounter++
                val normalized = slide.title.lowercase()
                    .replace(Regex("[^a-z0-9\\u0900-\\u097F\\s]"), "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val isDuplicate = normalized.isNotEmpty() && !seen.add(normalized)
                val missing = listOf(slide.optionA, slide.optionB, slide.optionC, slide.optionD).any { it.isNullOrBlank() }
                val ambiguous = slide.correctOption !in listOf("A", "B", "C", "D")

                val (status, note) = when {
                    isDuplicate -> {
                        duplicateCount++
                        ValidationStatus.DUPLICATE to "Duplicate question detected."
                    }
                    missing -> {
                        missingOptionsCount++
                        ValidationStatus.MISSING_OPTIONS to "Missing one or more options A–D."
                    }
                    ambiguous -> {
                        ambiguousCount++
                        ValidationStatus.AMBIGUOUS to "Correct answer missing or ambiguous."
                    }
                    else -> {
                        validCount++
                        ValidationStatus.VALID to "Verified 1-question slide"
                    }
                }
                slide.copy(
                    orderIndex = index.toLong(),
                    questionNumber = qCounter.toLong(),
                    validationStatus = status.name,
                    validationNote = note
                )
            }
        }

        return ParsedValidationSummary(
            slides = updated,
            totalQuestions = qCounter,
            validCount = validCount,
            duplicateCount = duplicateCount,
            missingOptionsCount = missingOptionsCount,
            ambiguousCount = ambiguousCount
        )
    }

    private data class MutableMcqDraft(
        var questionText: String = "",
        var optionA: String = "",
        var optionB: String = "",
        var optionC: String = "",
        var optionD: String = "",
        var correctOption: String = "",
        var explanation: String = ""
    )

    val SAMPLE_25_GK_MCQS = """
1. What is the capital of India?
A. Mumbai
B. New Delhi
C. Lucknow
D. Jaipur
Answer: B
Explanation: New Delhi is the capital of India.

2. What is the national animal of India?
A. Lion
B. Elephant
C. Tiger
D. Deer
Answer: C
Explanation: The Bengal Tiger is the national animal of India.

3. Who is known as the Father of the Indian Constitution?
A. Mahatma Gandhi
B. Dr. B. R. Ambedkar
C. Jawaharlal Nehru
D. Sardar Patel
Answer: B
Explanation: Dr. B. R. Ambedkar chaired the Drafting Committee of the Constituent Assembly.

4. Which planet is known as the Red Planet?
A. Venus
B. Jupiter
C. Mars
D. Saturn
Answer: C
Explanation: Iron oxide on Mars' surface gives it a reddish appearance.

5. What is the chemical symbol for Water?
A. CO2
B. H2O
C. O2
D. NaCl
Answer: B
Explanation: Water consists of two hydrogen atoms and one oxygen atom.

6. Which is the largest ocean in the world?
A. Atlantic Ocean
B. Indian Ocean
C. Arctic Ocean
D. Pacific Ocean
Answer: D
Explanation: The Pacific Ocean covers more than 30 percent of Earth's surface.

7. In which year did India gain independence?
A. 1942
B. 1945
C. 1947
D. 1950
Answer: C
Explanation: India became an independent nation on 15 August 1947.

8. Which gas do plants absorb during photosynthesis?
A. Oxygen
B. Nitrogen
C. Carbon Dioxide
D. Hydrogen
Answer: C
Explanation: Plants use sunlight, water, and carbon dioxide to produce glucose and oxygen.

9. What is the square root of 144?
A. 10
B. 11
C. 12
D. 14
Answer: C
Explanation: 12 multiplied by 12 equals 144.

10. भारत का राष्ट्रीय पक्षी कौन है? (Which is the national bird of India?)
A. कबूतर (Pigeon)
B. मोर (Peacock)
C. तोता (Parrot)
D. गरुड़ (Eagle)
Answer: B
Explanation: मोर (Indian Peacock) भारत का राष्ट्रीय पक्षी है।

11. Which river is known as the Ganga of the South?
A. Krishna
B. Kaveri
C. Godavari
D. Narmada
Answer: C
Explanation: The Godavari is the second longest river in India and is called Dakshin Ganga.

12. Who invented the telephone?
A. Thomas Edison
B. Nikola Tesla
C. Alexander Graham Bell
D. Guglielmo Marconi
Answer: C
Explanation: Alexander Graham Bell was awarded the first US patent for the telephone in 1876.

13. Which vitamin is produced when human skin is exposed to sunlight?
A. Vitamin A
B. Vitamin B12
C. Vitamin C
D. Vitamin D
Answer: D
Explanation: Ultraviolet B rays trigger Vitamin D synthesis in the skin.

14. How many states are there in India currently?
A. 27
B. 28
C. 29
D. 30
Answer: B
Explanation: India has 28 states and 8 union territories.

15. What is the SI unit of Force?
A. Joule
B. Watt
C. Newton
D. Pascal
Answer: C
Explanation: Force is measured in Newtons (N), named after Sir Isaac Newton.

16. Which monument is located in Agra?
A. Red Fort
B. Hawa Mahal
C. Taj Mahal
D. Charminar
Answer: C
Explanation: The Taj Mahal stands on the southern bank of the Yamuna river in Agra.

17. Which is the smallest prime number?
A. 0
B. 1
C. 2
D. 3
Answer: C
Explanation: 2 is the smallest and the only even prime number.

18. Who wrote the Indian National Anthem "Jana Gana Mana"?
A. Bankim Chandra Chatterjee
B. Rabindranath Tagore
C. Sarojini Naidu
D. Subhash Chandra Bose
Answer: B
Explanation: Rabindranath Tagore composed Jana Gana Mana in 1911.

19. Which organ pumps blood throughout the human body?
A. Lungs
B. Liver
C. Heart
D. Kidney
Answer: C
Explanation: The heart circulates oxygenated and deoxygenated blood through vessels.

20. भारत का संविधान कब लागू हुआ? (When did the Constitution of India come into effect?)
A. 15 August 1947
B. 26 November 1949
C. 26 January 1950
D. 2 October 1950
Answer: C
Explanation: 26 January 1950 is celebrated as Republic Day in India.

21. Which instrument is used to measure atmospheric pressure?
A. Thermometer
B. Barometer
C. Hygrometer
D. Anemometer
Answer: B
Explanation: A barometer measures atmospheric pressure for weather forecasting.

22. Which continent is known as the Dark Continent?
A. Asia
B. South America
C. Africa
D. Australia
Answer: C
Explanation: Africa was historically termed so by European explorers due to its vast uncharted interior.

23. What is 15% of 200?
A. 20
B. 25
C. 30
D. 35
Answer: C
Explanation: (15 / 100) × 200 = 30.

24. Which blood group is called the Universal Donor (Red Blood Cells)?
A. AB+
B. O-
C. A+
D. B-
Answer: B
Explanation: O-negative red blood cells lack A, B, and Rh antigens.

25. Which Indian space mission successfully landed near the lunar south pole in 2023?
A. Chandrayaan-1
B. Mangalyaan
C. Chandrayaan-3
D. Aditya-L1
Answer: C
Explanation: ISRO's Chandrayaan-3 Vikram lander touched down near the Moon's south pole on 23 August 2023.
""".trimIndent()
}

package com.homebase.app.data

/** Sorts shopping items into supermarket sections by keyword. */
object Aisles {
    val ORDER = listOf(
        "Fruit & veg", "Bakery", "Meat & fish", "Dairy & eggs", "Chilled", "Frozen",
        "Cupboard", "Drinks", "Snacks", "Household", "Toiletries", "Other",
    )

    private val KEYWORDS: Map<String, List<String>> = mapOf(
        "Fruit & veg" to listOf(
            "apple", "banana", "orange", "lemon", "lime", "grape", "berr", "melon", "pear", "peach", "plum", "mango",
            "pineapple", "kiwi", "avocado", "tomato", "potato", "onion", "garlic", "carrot", "parsnip", "turnip",
            "broccoli", "cauliflower", "cabbage", "lettuce", "salad", "spinach", "kale", "cucumber", "pepper",
            "courgette", "aubergine", "mushroom", "celery", "leek", "ginger", "chilli", "herb", "coriander",
            "parsley", "basil", "spring onion", "sweet potato", "beansprout", "rocket", "corn on",
        ),
        "Bakery" to listOf("bread", "loaf", "roll", "bagel", "wrap", "tortilla", "pitta", "naan", "croissant", "scone", "baguette", "brioche", "muffin", "crumpet"),
        "Meat & fish" to listOf(
            "chicken", "beef", "mince", "steak", "pork", "lamb", "bacon", "rasher", "sausage", "ham", "turkey",
            "chorizo", "salami", "fish", "salmon", "cod", "haddock", "tuna steak", "prawn", "shrimp", "mussel", "duck",
        ),
        "Dairy & eggs" to listOf("milk", "butter", "cheese", "cheddar", "mozzarella", "parmesan", "yog", "cream", "egg", "creme fraiche", "crème"),
        "Chilled" to listOf("hummus", "houmous", "pesto", "fresh pasta", "tofu", "dip", "coleslaw", "pastry", "juice"),
        "Frozen" to listOf("frozen", "ice cream", "chips", "peas", "fish fingers", "pizza", "ice cubes"),
        "Cupboard" to listOf(
            "pasta", "spaghetti", "penne", "rice", "noodle", "flour", "sugar", "salt", "oil", "vinegar", "stock",
            "tin", "tinned", "beans", "chickpea", "lentil", "sauce", "ketchup", "mayo", "mustard", "soy", "spice",
            "paprika", "cumin", "curry", "oregano", "cereal", "porridge", "oats", "honey", "jam", "peanut butter",
            "coffee", "tea", "cocoa", "stock cube", "gravy", "passata", "tomato puree", "coconut milk", "baking",
        ),
        "Drinks" to listOf("water", "cola", "coke", "lemonade", "beer", "wine", "cider", "squash", "drink", "soda", "tonic"),
        "Snacks" to listOf("crisps", "chocolate", "biscuit", "sweets", "popcorn", "nuts", "cracker", "bar"),
        "Household" to listOf(
            "toilet roll", "kitchen roll", "bin bag", "foil", "cling", "washing up", "detergent", "fabric",
            "dishwasher", "bleach", "cleaner", "sponge", "battery", "batteries", "light bulb", "laundry", "tablets",
        ),
        "Toiletries" to listOf("shampoo", "conditioner", "soap", "shower gel", "toothpaste", "toothbrush", "deodorant", "razor", "plaster", "paracetamol", "ibuprofen", "tissues"),
    )

    // Checked first so "tomato sauce" is Cupboard rather than Fruit & veg, "frozen peas" is Frozen, etc.
    private val PRIORITY = listOf("Frozen", "Household", "Toiletries", "Cupboard", "Snacks", "Drinks", "Dairy & eggs", "Bakery", "Meat & fish", "Chilled", "Fruit & veg")
    // Phrases whose words would otherwise land in the wrong aisle.
    private val PHRASES = mapOf(
        "tomato puree" to "Cupboard", "tomato sauce" to "Cupboard", "coconut milk" to "Cupboard",
        "peanut butter" to "Cupboard", "fish fingers" to "Frozen", "ice cream" to "Frozen",
        "kitchen roll" to "Household", "toilet roll" to "Household", "spring onion" to "Fruit & veg",
        "sweet potato" to "Fruit & veg", "stock cube" to "Cupboard", "washing up" to "Household",
        "frozen peas" to "Frozen", "orange juice" to "Chilled", "apple juice" to "Chilled",
    )

    fun categorise(item: String): String {
        val t = item.lowercase()
        PHRASES.entries.firstOrNull { it.key in t }?.let { return it.value }
        for (aisle in PRIORITY) {
            if (KEYWORDS.getValue(aisle).any { word(t, it) }) return aisle
        }
        return "Other"
    }

    /** True if [key] starts a word in [text] ("egg" matches "eggs" but not "veggie"). */
    private fun word(text: String, key: String): Boolean {
        var i = text.indexOf(key)
        while (i >= 0) {
            if (i == 0 || !text[i - 1].isLetter()) return true
            i = text.indexOf(key, i + 1)
        }
        return false
    }
}

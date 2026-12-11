package com.homebase.app

import com.homebase.app.web.RecipeImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeImportTest {
    private val url = "https://example.com/chilli"

    @Test
    fun readsRecipeInsideGraphWithSections() {
        val html = """
            <html><head><script type="application/ld+json">
            {"@context": "https://schema.org", "@graph": [
              {"@type": "WebPage", "name": "Chilli | Example"},
              {"@type": ["Recipe", "NewsArticle"], "name": "Easy chilli con carne",
               "totalTime": "PT1H15M", "recipeYield": ["4", "4 servings"],
               "recipeIngredient": ["500g beef mince", "1 onion, chopped", "400g tin kidney beans &amp; juice"],
               "recipeInstructions": [
                 {"@type": "HowToSection", "name": "Sauce", "itemListElement": [
                   {"@type": "HowToStep", "text": "<p>Fry the onion.</p>"},
                   {"@type": "HowToStep", "text": "Add the mince and brown it."}]},
                 {"@type": "HowToStep", "text": "Stir in the beans and simmer for 20 mins."}]}
            ]}
            </script></head><body>…</body></html>
        """.trimIndent()
        val r = RecipeImport.parse(html, url)!!
        assertEquals("Easy chilli con carne", r.name)
        assertEquals(listOf("500g beef mince", "1 onion, chopped", "400g tin kidney beans & juice"), r.ingredients)
        assertEquals(listOf("Fry the onion.", "Add the mince and brown it.", "Stir in the beans and simmer for 20 mins."), r.steps)
        assertEquals("1 hr 15 min", r.time)
        assertEquals("Serves 4", r.serves)
        assertEquals(url, r.link)
    }

    @Test
    fun readsPlainTextInstructions() {
        val html = """<script type="application/ld+json">{"@type": "Recipe", "name": "Flapjacks", "cookTime": "PT25M",
            "recipeYield": "Makes 12", "recipeIngredient": ["250g oats"], "recipeInstructions": "Melt the butter.\nStir in the oats.\nBake."}</script>"""
        val r = RecipeImport.parse(html, url)!!
        assertEquals(listOf("Melt the butter.", "Stir in the oats.", "Bake."), r.steps)
        assertEquals("25 min", r.time)
        assertEquals("Makes 12", r.serves)
    }

    @Test
    fun pagesWithoutARecipeGiveNothing() {
        assertNull(RecipeImport.parse("<html><p>Just a blog post</p></html>", url))
        assertNull(RecipeImport.parse("""<script type="application/ld+json">{"@type": "Article", "name": "News"}</script>""", url))
    }
}

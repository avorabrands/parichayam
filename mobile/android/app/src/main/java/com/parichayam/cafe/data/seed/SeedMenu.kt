package com.parichayam.cafe.data.seed

import com.parichayam.cafe.data.model.MenuItem

/**
 * The menu exactly as published in the Parichayam website (index.html): ids, names, prices,
 * veg flags, groups and "popular" flags (free-item offers removed at the owner's request, 8 Dec 2026). Used as the offline fallback until
 * the live menu (Firestore `menu_items`, seeded from the same data) has loaded.
 */
object SeedMenu {
    private val chefFavourites = listOf(
        "chicken-dum-biryani", "chicken-fry-piece-biryani", "boneless-biryani", "lollipop-biryani",
        "mughalai-biryani", "paneer-biryani", "mushroom-biryani", "dragon-chicken",
    )

    private data class Row(val id: String, val name: String, val price: Int, val veg: Boolean, val group: String, val offer: String, val popular: Boolean = false)

    private val rows = listOf(
        Row("chicken-dum-biryani", "Chicken Dum Biryani", 129, false, "nvb", "", true),
        Row("chicken-fry-piece-biryani", "Chicken Fry Piece Biryani", 149, false, "nvb", "", true),
        Row("boneless-biryani", "Boneless Biryani", 189, false, "nvb", ""),
        Row("lollipop-biryani", "Lollipop Biryani", 169, false, "nvb", ""),
        Row("mughalai-biryani", "Mughalai Biryani", 199, false, "nvb", "", true),
        Row("biryani-rice-plate", "Biryani Rice Plate", 89, false, "nvb", ""),
        Row("chicken-65-biryani", "Chicken 65 Biryani", 179, false, "nvb", ""),
        Row("mushroom-biryani", "Mushroom Biryani", 129, true, "vb", ""),
        Row("paneer-biryani", "Paneer Biryani", 149, true, "vb", "", true),
        Row("veg-dum-biryani", "Veg Dum Biryani", 109, true, "vb", "Served with salan & raita"),
        Row("veg-biryani-rice", "Veg Biryani Rice", 79, true, "vb", ""),
        Row("chilli-chicken", "Chilli Chicken", 199, false, "st", ""),
        Row("chicken-lollipop", "Chicken Lollipop", 199, false, "st", ""),
        Row("dragon-chicken", "Dragon Chicken", 229, false, "st", ""),
        Row("pepper-chicken", "Pepper Chicken", 229, false, "st", ""),
        Row("lemon-chicken", "Lemon Chicken", 239, false, "st", ""),
        Row("chocolate-milkshake", "Chocolate Milkshake", 70, true, "rm", ""),
        Row("vanilla-milkshake", "Vanilla Milkshake", 70, true, "rm", ""),
        Row("strawberry-milkshake", "Strawberry Milkshake", 70, true, "rm", ""),
        Row("blackcurrant-milkshake", "Blackcurrant Milkshake", 70, true, "rm", ""),
        Row("oreo-blast-milkshake", "Oreo Blast Milkshake", 70, true, "rm", ""),
        Row("kitkat-milkshake", "KitKat Milkshake", 70, true, "rm", ""),
        Row("bournville-chocolate-milkshake", "Bournville Chocolate Milkshake", 70, true, "rm", ""),
        Row("butterscotch-milkshake", "Butterscotch Milkshake", 70, true, "rm", ""),
        Row("double-milkshake", "Double Milk Shake", 90, true, "dm", ""),
        Row("choco-vanilla", "Choco Vanilla", 90, true, "dm", ""),
        Row("oreo-with-digestive", "Oreo with Digestive", 90, true, "dm", ""),
        Row("pista-with-vanilla", "Pista with Vanilla", 90, true, "dm", ""),
        Row("blackcurrant-with-vanilla", "Blackcurrant with Vanilla", 90, true, "dm", ""),
        Row("strawberry-with-vanilla", "Strawberry with Vanilla", 90, true, "dm", ""),
        Row("oreo-with-ice-cream", "Oreo with Ice Cream", 90, true, "dm", ""),
    )

    val items: List<MenuItem> = rows.mapIndexed { i, r ->
        MenuItem(
            id = r.id, name = r.name, price = r.price, veg = r.veg, group = r.group, offer = r.offer,
            popular = r.popular, chefFavourite = r.id in chefFavourites, sortOrder = i,
        )
    }
}

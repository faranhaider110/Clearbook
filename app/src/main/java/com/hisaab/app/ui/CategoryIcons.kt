package com.hisaab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Category icons in groups, each with words to search by. */
object CategoryIcons {
    val groups: List<Pair<String, List<Pair<String, String>>>> = listOf(
        "Food & drink" to listOf(
            "🍽️" to "dining restaurant eat out", "🍔" to "burger fast food", "🍕" to "pizza", "🍗" to "chicken broast",
            "🍖" to "bbq meat tikka", "🥘" to "karahi handi curry", "🍛" to "biryani rice curry", "🫓" to "roti naan paratha bread",
            "🥙" to "shawarma wrap", "🍜" to "noodles chinese", "🍣" to "sushi", "🥗" to "salad healthy", "🍰" to "cake dessert bakery",
            "🍦" to "ice cream yogurt dessert", "🍩" to "donut sweets", "🥐" to "bakery breakfast", "☕" to "coffee cafe",
            "🫖" to "chai tea dhaba", "🧃" to "juice drinks", "🥤" to "soft drink shake", "🍬" to "sweets mithai candy",
        ),
        "Groceries & home" to listOf(
            "🛒" to "groceries supermarket", "🥦" to "vegetables sabzi", "🍎" to "fruit", "🥛" to "milk dairy", "🥚" to "eggs",
            "🍞" to "bread", "🧂" to "spices kitchen", "🏠" to "home house household", "🛋️" to "furniture", "🧹" to "cleaning maid",
            "🧺" to "laundry", "🪴" to "plants garden", "🔨" to "repair tools hardware", "🧰" to "maintenance", "🛏️" to "bedding",
            "🏗️" to "construction building", "🔑" to "rent key", "🏘️" to "society maintenance",
        ),
        "Bills & utilities" to listOf(
            "💡" to "electricity bill light", "🔥" to "gas sui bill", "💧" to "water bill", "📱" to "mobile phone load package",
            "🌐" to "internet wifi broadband", "📺" to "tv cable netflix", "🧾" to "bill receipt", "📮" to "post courier",
            "🛡️" to "insurance", "🏛️" to "tax government fee", "⚡" to "generator ups solar",
        ),
        "Transport" to listOf(
            "🚗" to "car", "⛽" to "fuel petrol", "🔧" to "car maintenance workshop oil", "🛞" to "tyre", "🅿️" to "parking",
            "🚕" to "taxi careem uber indrive", "🛺" to "rickshaw", "🏍️" to "bike motorcycle", "🚌" to "bus metro", "🚆" to "train",
            "🚇" to "orange line metro", "🚲" to "bicycle", "🧽" to "car wash", "🛣️" to "toll motorway",
        ),
        "Shopping" to listOf(
            "🛍️" to "shopping", "👕" to "clothes", "👗" to "dress", "👟" to "shoes", "👜" to "bag", "⌚" to "watch",
            "💍" to "jewellery gold", "🕶️" to "glasses", "💻" to "laptop computer electronics", "🎧" to "headphones gadgets",
            "📦" to "online order parcel daraz", "🏷️" to "sale tag", "🧴" to "toiletries", "💄" to "makeup cosmetics",
        ),
        "Health & care" to listOf(
            "💊" to "medicine pharmacy", "🏥" to "hospital", "🩺" to "doctor clinic", "🦷" to "dentist", "👓" to "eye optician",
            "🧪" to "lab test", "💉" to "vaccine injection", "🏋️" to "gym fitness", "🧘" to "yoga wellness", "💈" to "barber salon grooming",
            "💅" to "beauty parlour",
        ),
        "Family & kids" to listOf(
            "👪" to "family", "🧸" to "kids toys", "🍼" to "baby", "🎒" to "school bag", "🎓" to "education fees university",
            "📚" to "books tuition", "✏️" to "stationery", "🧑‍🏫" to "tutor", "👵" to "parents elders", "🎂" to "birthday",
            "💒" to "wedding shaadi", "🎉" to "party celebration",
        ),
        "Faith & giving" to listOf(
            "🕌" to "mosque masjid", "🤲" to "charity sadqa zakat nazr niaz", "🕋" to "umrah hajj", "📿" to "prayer",
            "🎁" to "gift eidi", "🌙" to "ramadan iftar eid", "🐐" to "qurbani eid ul adha", "❤️" to "donation",
        ),
        "Work & money" to listOf(
            "💼" to "salary work office", "🏢" to "office business", "💰" to "income money savings", "🏦" to "bank",
            "💳" to "card credit", "📈" to "investment stocks", "🪙" to "gold coins", "🤝" to "committee loan lend",
            "🏧" to "atm cash withdrawal", "💵" to "cash", "🔁" to "transfer", "🧮" to "accounts fees", "🖨️" to "printing",
            "📊" to "business", "🧑‍💻" to "freelance software",
        ),
        "Leisure" to listOf(
            "🎮" to "games gaming", "🎬" to "movies cinema", "🎵" to "music spotify", "📖" to "reading", "⚽" to "football sports",
            "🏏" to "cricket", "🏸" to "badminton", "🎨" to "art hobby", "📷" to "photography", "🎟️" to "tickets events",
            "🚬" to "smoking cigarettes", "🎳" to "bowling fun",
        ),
        "Travel" to listOf(
            "✈️" to "flight travel", "🏨" to "hotel", "🧳" to "luggage trip", "🏖️" to "beach holiday", "⛰️" to "northern areas mountains",
            "🗺️" to "tour", "🛂" to "visa passport", "⛺" to "camping",
        ),
        "Pets & other" to listOf(
            "🐾" to "pets", "🐈" to "cat", "🐕" to "dog", "🐦" to "bird", "🌱" to "plants", "📌" to "misc other",
            "❓" to "unknown", "⭐" to "special", "🔒" to "personal",
        ),
    )
}

/** Searchable, grouped icon grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconPicker(selected: String, tint: Color, onPick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchField(q, { q = it }, "Search icons (fuel, chai, school…)", Modifier.fillMaxWidth(), MaterialTheme.colorScheme.surfaceContainerHighest)
        Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val needle = q.trim().lowercase()
            var any = false
            CategoryIcons.groups.forEach { (group, icons) ->
                val shown = icons.filter { needle.isEmpty() || it.second.contains(needle) || group.lowercase().contains(needle) }
                if (shown.isNotEmpty()) {
                    any = true
                    Text(group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        shown.forEach { (e, _) ->
                            val sel = e == selected
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (sel) tint.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceContainerHighest)
                                .then(if (sel) Modifier.border(2.dp, tint, RoundedCornerShape(12.dp)) else Modifier)
                                .clickable { onPick(e) }, contentAlignment = Alignment.Center) { Text(e, fontSize = 19.sp) }
                        }
                    }
                }
            }
            if (!any) Text("No icons match “$q”", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

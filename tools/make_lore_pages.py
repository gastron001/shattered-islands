#!/usr/bin/env python3
"""Writes the pages of the four books of the Shattered Islands (each by a different writer): assets/shatteredislands/lore/volume_N.json (the
layout read by client/LoreBookScreen) and their text, in English, Ukrainian and Russian, into
the lang files. Book 1 is the research log of the man who found solarium, book 2 the last
chapter of a mage's notes, book 3 the notebook of a miner who lived through the calamity, book 4
the last survivor's notes to the people who came to help. Also the note (volume_0.json), whose reading starts the
books' advancement tree. Also writes the books' names and their writers (item tooltips). Then checks that every page fits, measuring the text with Minecraft's own
glyph widths if a widths table is given (a JSON of character -> advance, made from the
game's font bitmaps):

  python3 tools/make_lore_pages.py [--widths widths.json]

Each writer has a hand of their own (HANDS; the fonts are made by tools/make_hand_fonts.py, run that first),
and the fit check measures each text in its writer's font.

Edit the text here, not in the lang files: running this replaces every shatteredislands.lore.*
key in them.
"""
import json
import os
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets",
                    "shatteredislands")
LANGS = ("en_us", "uk_ua", "ru_ru")
P = "shatteredislands.lore."

COMMON = {
    "log": ("Log %s", "Запис %s", "Запись %s"),
    "day": ("Day %s", "День %s", "День %s"),
    "label.day": ("day", "день", "день"),
    "label.night": ("night", "ніч", "ночь"),
    "label.glow": ("glow", "сяйво", "свечение"),
    "label.light": ("light held", "світло", "свет"),
    "label.ore": ("ore", "руда", "руда"),
    "label.bar": ("bar", "злиток", "слиток"),
    "label.charge": ("charge", "заряд", "заряд"),
    "label.iron": ("iron", "залізо", "железо"),
    "label.solarium": ("solarium", "солярій", "солярий"),
    "label.diamond": ("diamond", "алмаз", "алмаз"),
    "label.pig": ("pig", "свиня", "свинья"),
    "label.me": ("me", "я", "я"),
    "label.pick": ("pick", "кайло", "кирка"),
    "label.axe": ("axe", "сокира", "топор"),
    "label.shovel": ("shovel", "лопата", "лопата"),
}

# Volume I, page by page. An element is one of:
#   ("title", name), ("log", n, day), ("text", name, {opts}), ("gap", px),
#   ("image", file, w, h, [(label, x, y, align)], caption_name or None), ("recipe",),
#   ("learn", what): the page teaches that recipe when read long enough (see LEARN_PAGES)
#   ("leaf", file, page): the page is a torn leaf (textures/gui/lore/), that page showing through the tear
# with ("only", "create"|"no_create", element) to show it only with or without Create.
# Text names refer to TEXT below.
V1 = [
    [("gap", 60), ("text", "owner", {"center": True})],   # the inside of the front cover (see COVERS)
    [("log", 1, "1"), ("text", "l1"), ("image", "crater", 124, 56, [], "l1.cap")],
    [("log", 2, "2"), ("text", "l2"), ("text", "l2b")],
    [("log", 3, "4"), ("text", "l3"),
     ("image", "graph_glow", 124, 64, [("label.glow", 13, -1, "left"), ("label.day", 24, 54, "center"),
                                        ("label.night", 52, 54, "center"), ("label.day", 80, 54, "center"),
                                        ("label.night", 107, 54, "center")], None),
     ("text", "l3b")],
    [("log", 4, "6"), ("text", "l4")],
    [("log", 5, "11"), ("text", "l5"),
     ("image", "graph_smelt", 100, 60, [("label.light", 11, -2, "left"), ("label.ore", 31, 50, "center"),
                                         ("label.bar", 71, 50, "center")], None),
     ("text", "l5b")],
    [("log", 6, "12"), ("text", "l6")],
    [("log", 7, "15"), ("learn", "ingot"),
     ("only", "no_create", ("text", "l7")),
     ("only", "no_create", ("image", "pedestal", 132, 62, [], None)),
     ("only", "no_create", ("text", "l7.legend")),
     ("only", "create", ("text", "l7c")),
     ("only", "create", ("image", "create_works", 132, 58, [], None)),
     ("only", "create", ("text", "l7c.legend"))],
    [("log", 8, "19"),
     ("only", "no_create", ("text", "l8")),
     ("only", "no_create", ("image", "graph_charge", 124, 56, [("label.charge", 13, -1, "left"),
                                                                ("label.night", 65, 46, "center")], None)),
     ("only", "no_create", ("text", "l8b")),
     ("only", "create", ("text", "l8c")),
     ("only", "create", ("image", "ratio", 124, 48, [], None)),
     ("only", "create", ("text", "l8cb"))],
    [("log", 9, "20"), ("text", "l9"),
     ("image", "graph_hardness", 124, 48, [("label.iron", 51, 4, "right"), ("label.diamond", 51, 18, "right"),
                                            ("label.solarium", 51, 32, "right")], None),
     ("text", "l9b")],
    [("log", 10, "23"), ("text", "l10"), ("text", "l10b")],
    [("log", 11, "31"), ("text", "l11"), ("image", "levitation", 100, 64, [], "l11.cap"), ("text", "l11b")],
    [("log", 12, "34"), ("text", "l12"), ("gap", 6), ("text", "l12b")],
    [("log", 13, "40"), ("text", "l13"), ("image", "wing_frame", 132, 84, [], None)],
    [("text", "l13.legend"), ("gap", 4), ("text", "l13b")],
    [("text", "l13c"), ("recipe",), ("text", "l13d")],          # page 16: Lore.WINGS_PAGE
    [("log", 14, "47"), ("text", "l14")],
    [("log", 15, "48"), ("text", "l15"), ("image", "winged_pig", 112, 56, [], None), ("text", "l15b")],
    [("log", 16, "55"), ("text", "l16"), ("image", "blade_section", 112, 56, [], None), ("text", "l16.legend"),
     ("text", "l16b")],
    [("log", 17, "61"), ("text", "l17")],
    [("log", 18, "102"), ("text", "l18"), ("image", "family_tree", 124, 64, [], None), ("text", "l18b")],
    [("log", 19, "110"), ("text", "l19"),
     ("image", "graph_flight", 124, 56, [("label.pig", 87, 10, "left"), ("label.me", 87, 38, "left")], None)],
    [("log", 20, "117"), ("text", "l20", {"wobble": 1})],
    [("log", 21, "1??"), ("text", "l21", {"wobble": 1})],
    [("log", 22, "??"), ("text", "l22", {"wobble": 2}), ("image", "sun_scribble", 112, 72, [], None)],
    # The last leaf (these two are its sides) is torn: through the tear shows what lies under it, the back
    # cover while it lies to the right, the page before it once turned. The leaves after it are torn out.
    [("leaf", "log_leaf_front", 28), ("log", 23, "—"), ("text", "l23", {"wobble": 3})],
    [("leaf", "log_leaf_back", 25)],
    [("gap", 56), ("text", "mine", {"center": True, "wobble": 3, "scale": 3})],   # the inside of the back cover
]
WINGS_PAGE = 16
# Pages that teach a recipe when read long enough, by what they teach: (book, page, 1-based). They
# must match Lore.INGOT_PAGE, RITE_PAGE and TOOL_PAGE (checked against lore/Lore.java when this runs).
LEARN_PAGES = {"ingot": (1, 8), "rite": (2, 10), "multitool": (3, 9), "sword": (4, 14), "note": (0, 1)}
LEARN_CONSTANTS = {"ingot": "INGOT_PAGE", "rite": "RITE_PAGE", "multitool": "TOOL_PAGE", "sword": "SWORD_PAGE"}

TEXT = {
    "title": ("Research Log", "Журнал досліджень", "Журнал исследований"),
    "subtitle": ("Kept on the metal that fell with the light",
                 "Про метал, що впав разом зі світлом",
                 "О металле, упавшем вместе со светом"),
    "owner": ("Property of the workshop on the hill. If found, return it unread.",
              "Належить майстерні на пагорбі. Якщо знайдете, поверніть не читаючи.",
              "Принадлежит мастерской на холме. Если найдёте, верните не читая."),
    "l1": ("The light that fell last night came down in the hills past the mill. By morning there was a crater, "
           "still smoking, and in its walls veins of a metal I do not know.",
           "Світло, що впало минулої ночі, зійшло в пагорби за млином. Уранці там був кратер, ще димний, а в його "
           "стінах — жили металу, якого я не знаю.",
           "Свет, упавший прошлой ночью, сошёл в холмы за мельницей. К утру там был кратер, ещё дымящийся, а в его "
           "стенах — жилы металла, которого я не знаю."),
    "l1.cap": ("Where the light fell", "Де впало світло", "Где упал свет"),
    "l2": ("I went back with picks. Stone only scratches it; iron cuts it free. Orange as embers and warm to hold, "
           "even at midnight. The villagers will not come near. I have carried home a sackful.",
           "Я повернувся з кайлами. Камінь його лише дряпає, залізо — вирубує. Помаранчевий, мов жар, і теплий у "
           "руці навіть опівночі. Селяни не підходять. Я приніс додому цілий мішок.",
           "Я вернулся с кирками. Камень его лишь царапает, железо — вырубает. Оранжевый, как угли, и тёплый в "
           "руке даже в полночь. Крестьяне не подходят. Я принёс домой целый мешок."),
    "l2b": ("First question: where does the warmth come from?",
            "Перше питання: звідки це тепло?",
            "Первый вопрос: откуда это тепло?"),
    "l3": ("I set one piece on the sill and noted its glow every hour, for two days.",
           "Я поклав шматок на підвіконня й записував його сяйво щогодини, два дні.",
           "Я положил кусок на подоконник и записывал его свечение каждый час, два дня."),
    "l3b": ("It brightens all day and fades through the night. It drinks the sun.",
            "Він яскравішає весь день і згасає за ніч. Він п'є сонце.",
            "Он ярчает весь день и гаснет за ночь. Он пьёт солнце."),
    "l4": ("A week in a shut box: it is no colder, but gives no light. A piece cut from deep in the wall never "
           "glowed until I brought it out into the day.\n\nIt does not make light. It keeps it.",
           "Тиждень у зачиненій скрині: він не холоднішає, але й не світить. Шматок, вирубаний глибоко зі стіни, "
           "не світився, доки я не виніс його на день.\n\nВін не творить світло. Він його зберігає.",
           "Неделя в закрытом сундуке: он не холоднее, но и не светит. Кусок, вырубленный глубоко из стены, не "
           "светился, пока я не вынес его на день.\n\nОн не создаёт свет. Он его хранит."),
    "l5": ("Today I smelted a handful, as one does with any ore.",
           "Сьогодні я виплавив жменю, як роблять із будь-якою рудою.",
           "Сегодня я выплавил горсть, как делают с любой рудой."),
    "l5b": ("A mistake. The fire drove the light out of it.",
            "Помилка. Вогонь вигнав із нього світло.",
            "Ошибка. Огонь выгнал из него свет."),
    "l6": ("What came out is a dull grey bar, no better than tin. A chisel made of it chipped on the first stone. "
           "All that it was went out with the light.\n\nThe power is not in the metal. It must be given back.",
           "Вийшов тьмяний сірий злиток, не кращий за олово. Зубило з нього вищербилося об перший же камінь. "
           "Усе, чим він був, пішло разом зі світлом.\n\nСила не в металі. Її треба повернути.",
           "Вышел тусклый серый слиток, не лучше олова. Зубило из него выщербилось о первый же камень. "
           "Всё, чем он был, ушло вместе со светом.\n\nСила не в металле. Её нужно вернуть."),
    "l7": ("Sunstone takes the light gladly. I built a pedestal of it to hold the bar up to the sky.",
           "Сонячний камінь охоче бере світло. Я склав із нього п'єдестал, щоб підняти злиток до неба.",
           "Солнечный камень охотно берёт свет. Из него я сложил пьедестал для слитка."),
    "l7.legend": ("1) focus\n2), 4) polished sunstone\n3) pillar",
                  "1) фокус\n2), 4) полірований камінь\n3) колона",
                  "1) фокус\n2), 4) полированный\n3) колонна"),
    "l7c": ("Millstones grind sunstone to powder; the mixer takes one part to twenty of water; a spout pours "
            "the liquor on the bar.",
            "Жорна мелють сонячний камінь на порох; змішувач бере частину на двадцять води; носик ллє рідину на "
            "злиток.",
            "Жернова мелют камень в порошок; в смесителе часть на двадцать воды; носик льёт жидкость на "
            "слиток."),
    "l7c.legend": ("1) millstone\n2) mixer\n3) spout", "1) жорна\n2) змішувач\n3) носик",
                   "1) жернова\n2) смеситель\n3) носик"),
    "l8": ("Laid on the pedestal under open sky, the bar drinks the sun back in. At night, or under a roof, it "
           "waits, and keeps what it has.",
           "На п'єдесталі під відкритим небом злиток знову п'є сонце. Уночі чи під дахом він чекає й береже "
           "набране.",
           "На пьедестале под открытым небом слиток снова пьёт солнце. Ночью или под крышей он ждёт и хранит "
           "набранное."),
    "l8b": ("About three hours of full sun wake it.",
            "Близько трьох годин повного сонця пробуджують його.",
            "Три часа полного солнца будят его."),
    "l8c": ("A quarter bucket of the liquor to each bar, then the press beats it in, twice. The bar wakes under "
            "the hammer.",
            "Чверть відра рідини на злиток, потім прес двічі вбиває її всередину. Злиток прокидається під "
            "молотом.",
            "Четверть ведра жидкости на слиток, потом пресс дважды вбивает её внутрь. Слиток просыпается под "
            "молотом."),
    "l8cb": ("Powder, water, light.", "Порох, вода, світло.", "Порошок, вода, свет."),
    "l9": ("Woken, it does not wear at all. A tool of it, made properly, will outlive the light that fed it.",
           "Пробуджений, він зовсім не зношується. Знаряддя з нього, зроблене як слід, переживе світло, що його "
           "живило.",
           "Пробуждённый, он вовсе не изнашивается. Инструмент из него, сделанный как следует, переживёт свет, "
           "что его питал."),
    "l9b": ("Yet it strikes softer than diamond, and would guard a body worse.",
            "Та б'є він м'якше за алмаз і гірше захистив би тіло.",
            "Но бьёт он мягче алмаза и хуже защитил бы тело."),
    "l10b": ("One tool, made well, does the work of pick, axe, spade and hoe.",
             "Одне знаряддя заміняє кайло, сокиру, лопату й мотику.",
             "Один инструмент заменяет кирку, топор, лопату и мотыгу."),
    "l10": ("It takes enchantment almost as well as gold. It never cools. Nine nuggets make a bar, nine bars a "
            "block that glows by itself.\n\nNear sunstone it hums, and the stone seems to answer.",
            "Чари він приймає майже як золото. Він ніколи не холоне. Дев'ять самородків дають злиток, дев'ять "
            "злитків — брилу, що світиться сама.\n\nПоруч із сонячним каменем він гуде, і камінь ніби відповідає.",
            "Чары он принимает почти как золото. Он никогда не остывает. Девять самородков дают слиток, девять "
            "слитков — глыбу, что светится сама.\n\nРядом с солнечным камнем он гудит, и камень будто отвечает."),
    "l11": ("A bar left over a sunstone pillar overnight lay a finger's width above it by morning.",
            "Злиток, залишений на ніч над колоною із сонячного каменю, уранці лежав на палець вище.",
            "Слиток, оставленный на ночь над колонной из солнечного камня, утром лежал на палец выше."),
    "l11.cap": ("Measured twice.", "Виміряно двічі.", "Измерено дважды."),
    "l11b": ("It wants to rise, toward the sun.", "Він прагне вгору, до сонця.", "Он стремится вверх, к солнцу."),
    "l12": ("If one bar rises a finger's width, more of it, rightly shaped, could rise further and carry weight. "
            "Not a balloon. A wing.\n\nCould it lift a living thing?",
            "Якщо один злиток здіймається на палець, то більше металу правильної форми здійметься вище й понесе "
            "вагу. Не повітряна куля. Крило.\n\nЧи підніме воно живу істоту?",
            "Если один слиток поднимается на палец, то больше металла верной формы поднимется выше и понесёт вес. "
            "Не воздушный шар. Крыло.\n\nПоднимет ли оно живое существо?"),
    "l12b": ("I have not slept.", "Я не спав.", "Я не спал."),
    "l13": ("I know the shape now, though I never saw it. It came whole, like a memory: a frame like the bones of a "
            "wing.",
            "Тепер я знаю форму, хоч ніколи її не бачив. Вона прийшла цілою, як спогад: каркас, мов кістки крила.",
            "Теперь я знаю форму, хоть никогда её не видел. Она пришла целой, как воспоминание: каркас, как кости "
            "крыла."),
    "l13.legend": ("1) Four struts, the bones: each a rod of the metal bound along a pale carved column.\n\n"
                   "2) The heart: a block of it, held by four glowing stones.\n\n3) Two bars to bind them.",
                   "1) Чотири розпірки, кістки: кожна — стрижень металу, прикутий уздовж блідої різьбленої колони.\n\n"
                   "2) Серце: брила металу, яку тримають чотири сяйливі камені.\n\n3) Два злитки, щоб скріпити все.",
                   "1) Четыре распорки, кости: каждая — стержень металла, прикованный вдоль бледной резной колонны.\n\n"
                   "2) Сердце: глыба металла, которую держат четыре сияющих камня.\n\n3) Два слитка, чтобы скрепить всё."),
    "l13b": ("I do not know what the parts are called. I know how they look.",
             "Я не знаю, як звуться ці частини. Я знаю, який вони мають вигляд.",
             "Я не знаю, как зовутся эти части. Я знаю, как они выглядят."),
    "l13c": ("The frame, as I drew it:", "Каркас, як я його накреслив:", "Каркас, как я его начертил:"),
    "l13d": ("Too small for a man. Something smaller, then.",
             "Замалий для людини. Тоді для когось меншого.",
             "Слишком мал для человека. Тогда для кого-то поменьше."),
    "l14": ("It is made. I tried it for size on a pig from the farm below the hill. The straps fit well.\n\n"
            "When I went to take it off, I could not. There were no straps any more.",
            "Готово. Я приміряв його на свиню з ферми під пагорбом. Ремені сіли добре.\n\n"
            "Коли я захотів його зняти, то не зміг. Ременів уже не було.",
            "Готово. Я примерил его на свинью с фермы под холмом. Ремни сели хорошо.\n\n"
            "Когда я захотел его снять, то не смог. Ремней больше не было."),
    "l15": ("The frame has grown into the beast. This morning it flew: clumsily at first, then as if it had been "
            "born with wings.",
            "Каркас вріс у тварину. Сьогодні вранці вона полетіла: спершу незграбно, потім так, ніби народилася з "
            "крилами.",
            "Каркас врос в животное. Сегодня утром оно полетело: сперва неуклюже, потом будто родилось с крыльями."),
    "l15b": ("It comes back to the yard each evening.", "Щовечора вона повертається на подвір'я.",
             "Каждый вечер оно возвращается во двор."),
    "l16": ("I took a blade it had shed and cut it through.", "Я взяв скинуте нею лезо й розрізав його.",
            "Я взял сброшенное им лезвие и разрезал его."),
    "l16.legend": ("1) solarium\n2) bone\n3) sinew", "1) солярій\n2) кістка\n3) жили", "1) солярий\n2) кость\n3) жилы"),
    "l16b": ("Half metal, half pig. The wing is its own now.",
             "Півметалу, півсвині. Крило тепер її.",
             "Полметалла, полсвиньи. Крыло теперь её."),
    "l17": ("A cow and a sheep took their frames the same way, and fly as easily.\n\nHens will not take one: they "
            "peck at the struts until I take it away. Any beast of the field, it seems, but not those that have "
            "wings already.",
            "Корова й вівця прийняли свої каркаси так само й літають так само легко.\n\nКури не приймають: "
            "дзьобають розпірки, доки я не заберу каркас. Схоже, будь-яка польова тварина, але не ті, що вже мають "
            "крила.",
            "Корова и овца приняли свои каркасы так же и летают так же легко.\n\nКуры не принимают: клюют распорки, "
            "пока я не уберу каркас. Похоже, любое полевое животное, но не те, у кого уже есть крылья."),
    "l18": ("The sow has farrowed. Her boar has no wings. Every one of the piglets has them.",
            "Свиноматка опоросилася. Її кнур не має крил. Кожне порося їх має.",
            "Свиноматка опоросилась. У её хряка нет крыльев. У каждого поросёнка они есть."),
    "l18b": ("Small and soft-edged, of the same metal. It is in the blood now.",
             "Маленькі, з м'якими краями, з того самого металу. Це в крові.",
             "Маленькие, мягкие по краям, из того же металла. Это в крови."),
    "l19": ("I built a frame for myself. I can fly, but the wings fight me: they beat out of time and pull where I "
            "do not wish to go.",
            "Я збудував каркас і для себе. Я можу літати, але крила борються зі мною: б'ють не в такт і тягнуть "
            "туди, куди я не хочу.",
            "Я построил каркас и для себя. Я могу летать, но крылья борются со мной: бьют не в такт и тянут туда, "
            "куда я не хочу."),
    "l20": ("They never join me as they joined the beasts. Each night I unbuckle them, and they let me.\n\nThe "
            "beasts were made whole. Why not I?",
            "Вони ніколи не зростаються зі мною, як із тваринами. Щоночі я розстібаю їх, і вони мене "
            "відпускають.\n\nТварин вони зробили цілими. Чому не мене?",
            "Они никогда не срастаются со мной, как с животными. Каждую ночь я расстёгиваю их, и они меня "
            "отпускают.\n\nЖивотных они сделали целыми. Почему не меня?"),
    "l21": ("Since I first wore them I hear the metal at night: a low hum, like bees in the walls. I sleep beside "
            "the ingots now. I sent my apprentice away. No one else will touch it.",
            "Відколи я вперше їх надів, я чую метал уночі: тихе гудіння, мов бджоли в стінах. Тепер я сплю поруч "
            "зі злитками. Я відіслав учня. Ніхто інший його не торкнеться.",
            "С тех пор как я впервые их надел, я слышу металл по ночам: тихий гул, как пчёлы в стенах. Теперь я "
            "сплю рядом со слитками. Я отослал ученика. Никто другой его не тронет."),
    "l22": ("I counted the days wrong. It does not matter. There is more in the metal than flight. I have seen it. "
            "I have seen it in the §kxxxx§r sun.",
            "Я збився з ліку днів. Це не важливо. У металі є більше, ніж політ. Я це бачив. Я бачив це в §kxxxx§r "
            "сонці.",
            "Я сбился со счёта дней. Это не важно. В металле есть больше, чем полёт. Я это видел. Я видел это в "
            "§kxxxx§r солнце."),
    "l23": ("The world is not ready, and it will not have it from me. What comes next I keep for myself.\n\nLet "
            "them have their pigs.\n\nThe rest is mine.",
            "Світ не готовий, і від мене він цього не отримає. Те, що далі, я залишу собі.\n\nХай мають своїх "
            "свиней.\n\nРешта — моя.",
            "Мир не готов, и от меня он этого не получит. То, что дальше, я оставлю себе.\n\nПусть у них будут "
            "их свиньи.\n\nОстальное — моё."),
    "mine": ("MINE", "МОЄ", "МОЁ"),
}

# Book 2, the mage's notes. Everything before the last chapter was torn away with the cover: the first
# opening shows on the left only the stubs of the torn-out leaves (lore_mage_first, tools/make_lore_book.py),
# and on the right the last page left of the chapter before, ending his thought, where the last begins.
V2 = [
    [],
    [("text", "prev"), ("gap", 10), ("title", "chapter"), ("gap", 4), ("text", "chapter_sub", {"center": True})],
    [("heading", "h1"), ("text", "m1")],
    [("text", "m2")],
    [("text", "m3")],
    [("heading", "h2"), ("text", "m4"), ("image", "mage_wing_study", 128, 58, [], None), ("text", "m4.legend")],
    [("text", "m5"), ("image", "mage_drain", 124, 56, [], "m5.cap")],
    [("heading", "h3"), ("text", "m6")],
    [("image", "mage_sigil", 96, 72, [], None), ("text", "m7")],
    [("text", "m8"), ("learn", "rite"), ("image", "mage_rite", 110, 63, [], None), ("text", "m8.legend")],
    [("text", "m8b"), ("gap", 8), ("heading", "h4"), ("text", "m9")],
    [("text", "m10")],
    [("text", "m10b"), ("gap", 6), ("text", "m11")],
    [("text", "m12")],
    [("image", "mage_machine", 124, 72, [], None), ("text", "m13")],
    # The last words, and the ink over them: counted back from the end of them (three lines in every language).
    [("text", "m14"), ("text", "m15", {"wobble": 2}), ("overlay", "ink_spill", 0, -46, 132, 64, True)],
]

TEXT2 = {
    "prev": ("and so a circle holds only as long as the one who drew it still believes in it. That is the whole of "
             "the secret, and the reason so few ever keep it.\n\nOf that, enough. The snow is going.",
             "і тому коло тримається лише доти, доки той, хто його накреслив, ще в нього вірить. У цьому вся таємниця, "
             "і тому так мало хто її зберігає.\n\nДосить про це. Сніг сходить.",
             "и потому круг держится лишь до тех пор, пока тот, кто его начертил, ещё в него верит. В этом весь "
             "секрет, и потому так мало кто его хранит.\n\nДовольно об этом. Снег сходит."),
    "chapter": ("Chapter XIV", "Розділ XIV", "Глава XIV"),
    "chapter_sub": ("Of a man of science, and his wings", "Про людину науки та її крила",
                    "О человеке науки и его крыльях"),
    "h1": ("First night of the thaw", "Перша ніч відлиги", "Первая ночь оттепели"),
    "m1": ("The man from the workshop on the hill came to my tower tonight. I know him by his talk: he has told "
           "half the valley that magic is a fluke, a trick of the light, and that all of it can be explained, or "
           "done better, without it.",
           "Сьогодні до моєї вежі прийшов чоловік із майстерні на пагорбі. Я знаю його з балачок: він переконав "
           "пів долини, що магія — випадковість, гра світла, і що все можна пояснити або зробити краще без неї.",
           "Сегодня к моей башне пришёл человек из мастерской на холме. Я знаю его по разговорам: он убедил "
           "пол-долины, что магия — случайность, игра света, и что всё можно объяснить или сделать лучше без неё."),
    "m2": ("And yet there he stood at my door, asking for a spell.\n\nHe has found something, he says, that spends "
           "power faster than anything can feed it. He wants it to spend less, or to hold more. He would not say "
           "what it is.",
           "І все ж він стояв біля моїх дверей і просив про чари.\n\nВін знайшов щось, каже, що витрачає силу "
           "швидше, ніж будь-що може її дати. Він хоче, щоб воно витрачало менше або вміщало більше. Що це, він "
           "не сказав.",
           "И всё же он стоял у моей двери и просил о чарах.\n\nОн нашёл что-то, говорит, что тратит силу быстрее, "
           "чем что-либо может её дать. Он хочет, чтобы оно тратило меньше или вмещало больше. Что это, он не "
           "сказал."),
    "m3": ("Instead he set a pair of wings on my table: bones of a bright orange metal, warm to the touch, hung "
           "with blades like feathers.\n\n\"If it works on these,\" he said, \"it will work on the thing I do not "
           "yet understand.\"",
           "Натомість він поклав на мій стіл пару крил: кістки з яскравого помаранчевого металу, теплі на дотик, "
           "обвішані лезами, мов пір'ям.\n\n«Якщо подіє на них, — сказав він, — то подіє й на те, чого я ще не "
           "розумію».",
           "Вместо этого он положил на мой стол пару крыльев: кости из яркого оранжевого металла, тёплые на ощупь, "
           "увешанные лезвиями, как перьями.\n\n«Если подействует на них, — сказал он, — то подействует и на то, "
           "чего я ещё не понимаю»."),
    "h2": ("Ninth night", "Дев'ята ніч", "Девятая ночь"),
    "m4": ("There is no enchantment in them at all, and still they fly. The metal holds the sun and spends it as "
           "they beat.",
           "У них немає жодних чарів, і все ж вони літають. Метал тримає сонце й витрачає його з кожним змахом.",
           "В них нет никаких чар, и всё же они летают. Металл держит солнце и тратит его с каждым взмахом."),
    "m4.legend": ("1) a strut: the sun goes in along the rod and out through the blades",
                  "1) розпірка: сонце входить уздовж стрижня й виходить крізь леза",
                  "1) распорка: солнце входит вдоль стержня и выходит сквозь лезвия"),
    "m5": ("They empty fast in the air and fill again on the ground, like a cup with a crack in it.",
           "У повітрі вони швидко порожніють, а на землі знову наповнюються, мов чаша з тріщиною.",
           "В воздухе они быстро пустеют, а на земле снова наполняются, как чаша с трещиной."),
    "m5.cap": ("Violet: as they are. Gold: as they could be.", "Фіолетове: як є. Золоте: як могло б бути.",
               "Фиолетовое: как есть. Золотое: как могло бы быть."),
    "h3": ("Twentieth night", "Двадцята ніч", "Двадцатая ночь"),
    "m6": ("No enchantment I know of answers this. The table offers nothing, the old books nothing. A spell for "
           "this would have to be made, not found.\n\nSo I am making one.",
           "Жодні відомі мені чари на це не відповідають. Стіл нічого не пропонує, старі книги теж. Такі чари "
           "доведеться створити, а не знайти.\n\nТож я їх створюю.",
           "Никакие известные мне чары на это не отвечают. Стол ничего не предлагает, старые книги тоже. Такие "
           "чары придётся создать, а не найти.\n\nТак что я их создаю."),
    "m7": ("It binds into a book like any other enchantment, but no table of ours will write it. In his world "
           "the tables will not enchant at all: there it has to be called down into a table by other means.",
           "Вони вплітаються в книгу, як і будь-які чари, але жоден наш стіл їх не напише. У його світі столи "
           "взагалі не чарують: там ці чари треба закликати в стіл інакше.",
           "Они вплетаются в книгу, как и любые чары, но ни один наш стол их не напишет. В его мире столы вовсе не "
           "зачаровывают: там эти чары нужно призвать в стол иначе."),
    "m8": ("The rite, as I worked it out:", "Обряд, як я його вивів:", "Обряд, как я его вывел:"),
    "m8.legend": ("1) a table, the book on it\n2) a sunstone pedestal on each side, 1-3 blocks of open space away, all "
                  "alike: two solarium nuggets, a whole cloud, bottled rift air",
                  "1) стіл, на ньому книга\n2) п'єдестал із сонячного каменю з кожного боку, за 1-3 вільні блоки, "
                  "усі однаково: два солярієві самородки, ціла хмара, повітря Розлому в пляшці",
                  "1) стол, на нём книга\n2) пьедестал из солнечного камня с каждой стороны, в 1-3 блоках, "
                  "все одинаково: два самородка солярия, целое облако, склянка воздуха Разлома"),
    "m8b": ("By day, under open sky. A book already bound may be laid down again, up to three times.",
            "Удень, під відкритим небом. Уже вплетену книгу можна покласти знову, до трьох разів.",
            "Днём, под открытым небом. Уже вплетённую книгу можно положить снова, до трёх раз."),
    "h4": ("Fortieth night", "Сорокова ніч", "Сороковая ночь"),
    "m9": ("He came back tonight. He did not greet me. He asked only whether it was done, and whether he might "
           "see it work.",
           "Сьогодні він повернувся. Не привітався. Лише спитав, чи готово, і чи можна побачити, як воно діє.",
           "Сегодня он вернулся. Не поздоровался. Лишь спросил, готово ли, и можно ли увидеть, как оно действует."),
    "m10": ("I laid the book on his wings at the anvil. He flew three times around my tower, and three times "
            "again, and came down with light still in them.\n\nIt works, better than I had hoped. He did not smile.",
            "Я наклав книгу на його крила на ковадлі. Він тричі облетів мою вежу, і ще тричі, і спустився, а "
            "світло в них ще лишалося.\n\nПрацює, краще, ніж я сподівався. Він не всміхнувся.",
            "Я наложил книгу на его крылья на наковальне. Он трижды облетел мою башню, и ещё трижды, и спустился, "
            "а свет в них ещё оставался.\n\nРаботает, лучше, чем я надеялся. Он не улыбнулся."),
    "m10b": ("It does not bind to the wings, I see now, but to the light they hold. Anything that spends "
             "solarium's light should take it as well.",
             "Тепер я бачу: чари вплітаються не в крила, а в світло, яке вони тримають. Усе, що витрачає світло "
             "солярію, має прийняти їх так само.",
             "Теперь я вижу: чары вплетаются не в крылья, а в свет, который они держат. Всё, что тратит свет "
             "солярия, должно принять их так же."),
    "m11": ("I asked him then what had brought a man like him to a man like me. What was this thing he did not "
            "yet understand?",
            "Тоді я спитав, що привело таку людину, як він, до такої людини, як я. Що це за річ, якої він ще не "
            "розуміє?",
            "Тогда я спросил, что привело такого человека, как он, к такому человеку, как я. Что это за вещь, "
            "которой он ещё не понимает?"),
    "m12": ("An old machine, he said. Older than anything he had seen, built on the same principles as his wings. "
            "But it drinks more power than it could ever give back. More than the sun itself could give it.",
            "Стара машина, сказав він. Старша за все, що він бачив, збудована за тими ж засадами, що й його крила. "
            "Але вона п'є більше сили, ніж будь-коли могла б віддати. Більше, ніж могло б дати саме сонце.",
            "Старая машина, сказал он. Старше всего, что он видел, построенная на тех же началах, что и его "
            "крылья. Но она пьёт больше силы, чем когда-либо могла бы отдать. Больше, чем могло бы дать само "
            "солнце."),
    "m13": ("He drew it for me, badly. He would not say where it lies.",
            "Він намалював її для мене, погано. Де вона, він не сказав.",
            "Он нарисовал её для меня, плохо. Где она, он не сказал."),
    "m14": ("\"It may be a broken god,\" he said, and laughed the way men laugh when they are not joking.\n\nI do "
            "not think this will end well. I do not think he",
            "«Можливо, це зламаний бог», — сказав він і засміявся так, як сміються, коли не жартують.\n\nНе думаю, "
            "що це скінчиться добре. Не думаю, що він",
            "«Возможно, это сломанный бог», — сказал он и рассмеялся так, как смеются, когда не шутят.\n\nНе "
            "думаю, что это кончится хорошо. Не думаю, что он"),
    "m15": ("§kunderstands what it is asking§r of him, or what it §kwill ask of us when§r",
            "§kрозуміє, чого воно від нього§r хоче, і чого воно §kзахоче від нас, коли§r",
            "§kпонимает, чего оно от него§r хочет, и чего оно §kзахочет от нас, когда§r"),
}

# Volume III: the notebook of a miner who lived through the calamity. Written in pencil, days
# after, looking back; worn, and dusted with solarium where his hands held it. It stops partway:
# the pages after are left blank.
V3 = [
    [("gap", 60), ("text", "owner", {"center": True})],   # the inside of the front cover
    [("text", "n1")],
    [("heading", "h1"), ("text", "n2")],
    [("text", "n2b")],
    [("text", "n3")],
    [("heading", "h2"), ("text", "n4")],
    [("heading", "h3"), ("text", "n5")],
    [("heading", "h4"), ("text", "n6"), ("overlay", "solarium_smudge", 0, -34, 132, 40, True)],
    [("text", "n7"), ("learn", "multitool"), ("image", "miner_tool", 120, 60, [("label.pick", 12, 48, "center"), ("label.axe", 106, 46, "center"),
                                                       ("label.shovel", 92, 2, "left")], "n7.cap")],
    [("text", "n8")],
    [("text", "n9")],
    [("text", "n10"), ("image", "miner_sphere", 112, 62, [], None)],
    [("heading", "h5"), ("text", "n11")],
    [("text", "n12")],
    [("text", "n13")],
    [("text", "n14")],
    [("heading", "h6"), ("text", "n15")],
    [("text", "n16")],
    [("gap", 1)],
    [("gap", 1)],
]

TEXT3 = {
    "title": ("Notebook", "Записник", "Записная книжка"),
    # He taught himself to write: words misspelt, and some crossed out (§m) and written again.
    "owner": ("Lower solarium seam, thrid crew. Pencil, and whatever was left of me.",
              "Нижній солярієвий пласт, третя бригада. Олівець і те, шо від мене лишилося.",
              "Нижний солярийный пласт, третья бригада. Карандаш и то, што от меня осталось."),
    "n1": ("I need to pull myself together after these last §mfew§r couple days.\n\nA freind of mine once told me that "
           "keeping a notebook helped him do just that. So im trying it. Not like there's much else to do out here, "
           "besides staying alive.",
           "Мені треба зібратися докупи після цих §mдекількох§r кількох днів.\n\nОдин мій друг колись казав, шо "
           "записник допоміг йому саме з цим. Тож пробую. Не те щоб тут було чим ще зайнятися, крім як виживати.",
           "Мне нужно собраться после этих §mнескольки§r нескольких дней.\n\nОдин мой друг как-то говорил, что "
           "записная книжка помогла ему именно с этим. Так что пробую. Не то штобы тут было чем ищо заняться, кроме "
           "как выживать."),
    "h1": ("Two weeks ago", "Два тижні тому", "Две недели назад"),
    "n2": ("We were down in the solarium mines, same as allways, digging out what's left of the stars that fell here. "
           "They all came down in the same place, as if somthing pulled them.",
           "Ми були внизу, в солярієвих шахтах, як завжди: видобували те, шо лишилося від зір, які тут упали. Усі "
           "вони впали в одне місце, ніби щось їх притягло.",
           "Мы были внизу, в солярийных шахтах, как всегда: добывали то, что осталось от звёзд, упавших сдесь. Все "
           "они упали в одно место, буд-то что-то их притянуло."),
    "n2b": ("The stuff was ordered not long ago, by some man in glasses and a §mlab§r labratory coat.\n\nAll I "
            "remember of him is that he didn't look healthy. Or sane.",
            "Цю руду нещодавно замовив якийсь чоловік в окулярах і §mлаборат§r лабараторному халаті.\n\nПамятаю "
            "тільки, шо вигляд він мав нездоровий. І несповна розуму.",
            "Эту руду недавно заказал какой-то человек в очках и §mлабар§r лабараторном халате.\n\nПомню только, что "
            "выглядел он нездоровым. И не в своём уме."),
    "n3": ("One of the lads broke into a cave. In it sat a big black sphere, and nothing else.\n\nWe walked round it "
           "and poked at it, but nobody could say what it was. Then the foreman called us back to work. He said he'd "
           "rite a §mrep§r report.",
           "Один із хлопців пробився в печеру. Там лежала велика чорна сфера, і більше нічого.\n\nМи обійшли її, "
           "потицяли, але ніхто не зміг сказати, шо це. Тоді бригадір покликав нас назад до роботи. Сказав, шо "
           "напише §mзвит§r звіт.",
           "Один из ребят пробился в пещеру. Там лежала большая чёрная сфера, и больше ничего.\n\nМы обошли её, "
           "потыкали, но никто не смог сказать, что это. Тогда бригадир позвал нас обратно к работе. Сказал, что "
           "напишет §mотчот§r отчёт."),
    "h2": ("The next day", "Наступного дня", "На следующий день"),
    "n4": ("That man was standing in front of the sphere. Crooked smile, big glasses, studying it and mumbling to "
           "himself. I didn't think much of it. We still had a §mqouta§r quota to make.",
           "Той чоловік стояв перед сферою. Крива усмішка, великі окуляри, роздивлявся її й щось бурмотів собі під "
           "ніс. Я не надав цьому значення. У нас іще була §mнорму§r норма.",
           "Тот человек стоял перед сферой. Кривая улыбка, большие очки, разглядывал её и что-то бармотал себе под "
           "нос. Я не придал этому значения. У нас ещё была §mнарма§r норма."),
    "h3": ("Three days after", "Три дні по тому", "Три дня спустя"),
    "n5": ("Nothing strange. Same mine, same quota. Only him, allways in the same spot I'd seen him in the day before.",
           "Нічого дивного. Та сама шахта, та сама норма. Тіки він, завжди на тому самому місці, де я бачив його "
           "напередодні.",
           "Ничего странного. Та же шахта, та же норма. Только он, всегда на том же месте, где я видел его "
           "накануне."),
    "h4": ("The forth day", "Четвертий день", "Четвёртый день"),
    "n6": ("Around midday he came down to us while we were cutting a fresh vein, and asked for two men and a bit of "
           "solarium. Me and my mate went with him, carrying a small batch, §mwandering§r wondering what he wanted it "
           "for. The stuff is near useless: just a stone that shines in the sun.",
           "Близько полудня він спустився до нас, поки ми рубали нову жилу, і попросив двох людей і трохи солярію. Ми "
           "з напарником пішли з ним, несучи невелику партію, і §mгодали§r гадали, навіщо вона йому. Та руда майже ні "
           "на шо не годиться: просто камінь, шо сяє на сонці.",
           "Около полудня он спустился к нам, пока мы рубили новую жилу, и попросил двух человек и немного солярия. "
           "Мы с напарником пошли с ним, неся небольшую партию, и §mгодали§r гадали, зачем она ему. Эта руда почти ни "
           "на что не годится: просто камень, который сияет на солнце."),
    "n7": ("At the sphere, the one we'd passed a hundred times going in and out, he pointed at some tools lying there "
           "and told us to pick them up. Strange §mthigns§r things. Like this:",
           "Біля сфери, повз яку ми сто разів проходили туди й назад, він показав на якісь інструменти й сказав їх "
           "узяти. Дивні §mштукі§r штуки. Ось такі:",
           "У сферы, мимо которой мы сто раз проходили туда и обратно, он указал на какие-то инструменты и велел их "
           "взять. Странные §mшдуки§r штуки. Вот такие:"),
    "n7.cap": ("All of it in one. Can't draw it better.", "Усе в одному. Краще не намалюю.",
               "Всё в одном. Лучше не нарисую."),
    "n8": ("We didn't ask. We picked them up and waited.\n\nThen he told us to dig the sphere out with them. Said it "
           "would be usefull to know what the tool could do, and what was hidden under the stone.",
           "Ми нічого не питали. Узяли їх і чекали.\n\nТоді він сказав викопати ними сферу. Мовляв, корисно буде "
           "дізнатися, на шо здатен цей інструмент і шо сховано під каменем.",
           "Мы ничего не спрашивали. Взяли их и ждали.\n\nТогда он велел выкопать ими сферу. Мол, полезно будет "
           "узнать, на што способен этот инструмент и што спрятано под камнем."),
    "n9": ("It cut easier then any pick I've ever held, and with every swing it felt lighter. We didn't notice we'd "
           "cleared the whole floor untill the shift was over.\n\nHe said we were free to go. No thanks, nothing. "
           "Just that same smile.",
           "Він рубав легше за будь-яке кайло, яке я тримав, і з кожним замахом ставав легшим. Ми й не помітили, як "
           "розчистили всю долівку, аж поки не скінчилася зміна.\n\nВін сказав, шо ми вільні. Ні подяки, нічого. "
           "Тіки та сама усмішка.",
           "Он рубил легче любой кирки, што я держал, и с каждым взмахом становился легче. Мы и не заметили, как "
           "расчистили весь пол, пока не кончилась смена.\n\nОн сказал, что мы свободны. Ни спасибо, ничего. Только "
           "та же улыбка."),
    "n10": ("After that we went back to work. Now and then I'd see him circling the sphere, §mwatchin§r watching "
            "something.",
            "Після цього ми повернулися до роботи. Час від часу я бачив, як він ходить довкола сфери й щось "
            "§mвиглядаї§r виглядає.",
            "После этого мы вернулись к работе. Время от времени я видел, как он ходит вокруг сферы и что-то "
            "§mвысмотривает§r высматривает."),
    "h5": ("Three days ago", "Три дні тому", "Три дня назад"),
    "n11": ("He came with a strange book, a sun on its cover. He stood by the sphere and read from it §maloud§r out "
            "loud.\n\nThe thing began to glow, purple at first. Then the purple faded, and it was coverd in orange "
            "lines.",
            "Він прийшов із дивною книгою, на обкладенці якої було сонце. Став біля сфери й почав читати з неї "
            "§mв голос§r вголос.\n\nТа штука засвітилася, спершу фіолетовим. Потім фіолетове згасло, і її вкрили "
            "помаранчеві лінії.",
            "Он пришёл со странной книгой, на обложке которой было солнце. Встал у сферы и начал читать из неё "
            "§mв слух§r вслух.\n\nЭта штука засветилась, сперва фиолетовым. Потом фиолетовое погасло, и её покрыли "
            "аранжевые линии."),
    "n12": ("And then... the whole cave started rumbeling. We ran for the shafts.\n\nHe just stood there, laughing like "
            "a madman. I never saw him again. Nor most of the people I knew.",
            "А тоді... уся печера загула. Ми кинулися до стовбурів.\n\nА він просто стояв і реготав, як божевільний. "
            "Більше я його не бачив. Як і більшості тих, кого знав.",
            "А потом... вся пещера загудела. Мы бросились к стволам.\n\nА он просто стоял и хохотал, как "
            "сумашедший. Больше я его не видел. Как и большинства тех, кого знал."),
    "n13": ("The ground kept shaking and cracks opened up, for no reason I could see. The piece of land I stood on "
            "began to rise, and swung up into the sky with other pieces. I could still see the ground below. Not for "
            "long. A heavy §mfogg§r fog rolled in over everything.",
            "Земля тряслася далі, і розкривалися тріщини, невідомо чому. Шмат землі, на якому я стояв, почав "
            "підійматися й злетів у небо разом з іншими шматками. Землю внизу ще було видно. Недовго. Усе накрив "
            "густий §mтумань§r туман.",
            "Земля продолжала трястись, и раскрывались трещины, непонятно отчего. Кусок земли, на котором я стоял, "
            "начал подниматься и взмыл в небо вместе с другими кусками. Землю внизу ещё было видно. Недолго. Всё "
            "накрыл густой §mтумман§r туман."),
    "n14": ("After that came screaming, and the grinding of some great metal thing, for days on end.\n\nI think I'll "
            "hear it in my §mnightmars§r nightmares.",
            "Після того були крики й скрегіт якоїсь величезної металевої штуки, днями поспіль.\n\nМабуть, я чутиму "
            "це в §mкашмарах§r кошмарах.",
            "После этого были крики и скрежет какой-то огромной металлической штуки, днями напролёт.\n\nНаверное, я "
            "буду слышать это в §mкашмарах§r кошмарах."),
    "h6": ("Now", "Тепер", "Сейчас"),
    "n15": ("Life is hard. There's hardly any food up here. Only small ponds of water nearby; the bigger ones must "
            "of stayed down in the fog.\n\nIt's hard to breathe this high, but I've breathed worse air down the "
            "shafts.",
            "Жити важко. Їжі тут майже немає. Поблизу тіки маленькі ставки з водою; більші, мабуть, лишилися внизу, "
            "в тумані.\n\nНа такій висоті важко дихати, але в шахтах я дихав і гіршим повітрям.",
            "Жить тяжело. Еды здесь почти нет. Поблизости только маленькие пруды с водой; те, что побольше, наверное, "
            "остались внизу, в тумане.\n\nНа такой высоте тяжело дышать, но в шахтах я дышал и воздухом похуже."),
    "n16": ("I guess thats all that happened.\n\nI hope it's not the end for me. And I hope I'm not the only one "
            "left.",
            "Мабуть, це все, шо сталося.\n\nСподіваюся, це ще не кінець для мене. І шо я тут не один такий, хто "
            "вцілів.",
            "Наверное, это всё, что случилось.\n\nНадеюсь, это ищо не конец для меня. И что я сдесь не один такой, "
            "кто уцелел."),
}

# Book 4, the last survivor's notes: left for the people who were asked for help. The hand grows
# weak towards the end ("wobble"), and the joke he ends on breaks off in the middle of a word, the
# pen dragged down the page (survivor_trail, from where the last line stopped). Nothing after it.
V4 = [
    [("gap", 60), ("text", "owner", {"center": True})],   # the inside of the front cover
    [("text", "s1")],
    [("heading", "h1"), ("text", "s2")],
    [("text", "s3")],
    [("text", "s4")],
    [("heading", "h2"), ("text", "s5")],
    [("text", "s6")],
    [("text", "s7")],
    [("text", "s8")],
    [("heading", "h3"), ("text", "s9")],
    [("heading", "h4"), ("text", "s10")],
    [("heading", "h5"), ("text", "s11")],
    [("text", "s11b")],
    [("text", "s12"), ("learn", "sword"), ("image", "survivor_sword", 112, 112, [], "s12.cap")],
    [("text", "s13"), ("image", "survivor_chains", 124, 66, [], None)],
    [("heading", "h6"), ("text", "s14")],
    [("heading", "h7"), ("text", "s15")],
    [("text", "s16"), ("image", "survivor_rift", 120, 82, [], None), ("text", "s16b")],
    [("heading", "h8"), ("text", "s17")],
    [("heading", "h9"), ("text", "s18", {"wobble": 1})],
    [("text", "s19", {"wobble": 1})],
    [("text", "s20", {"wobble": 2}), ("overlay", "survivor_trail", -2, 0, 40, 72, "after_text")],
]

TEXT4 = {
    "title": ("Last Survivor's Notes", "Записки останнього вцілілого", "Записки последнего уцелевшего"),
    "owner": ("To the people who came to help.", "Людям, які прийшли на допомогу.",
              "Людям, которые пришли на помощь."),
    "s1": ("Ten years have passed since the day we sent our request for help.\n\nIt would be a shame if I wrote all "
           "this and no one read it in the end. So please, do. My hand already hurts.",
           "Минуло десять років від дня, коли ми надіслали прохання про допомогу.\n\nБуде прикро, якщо я все це "
           "напишу, а ніхто так і не прочитає. Тож прочитайте, будь ласка. У мене вже рука болить.",
           "Прошло десять лет с того дня, как мы отправили просьбу о помощи.\n\nБудет обидно, если я всё это напишу, "
           "а никто так и не прочтёт. Так что прочтите, пожалуйста. У меня уже рука болит."),
    "h1": ("From the beginning", "Від самого початку", "С самого начала"),
    "s2": ("One day the islands rose into the sky.\n\nFrom time to time we heard a scratching noise, and people "
           "screaming. You can't hear them any more.",
           "Одного дня острови піднялися в небо.\n\nЧас від часу було чути скрегіт і крики людей. Тепер їх уже не "
           "чути.",
           "Однажды острова поднялись в небо.\n\nВремя от времени был слышен скрежет и крики людей. Теперь их уже не "
           "слышно."),
    "s3": ("Those of us who stayed alive started forming groups and looking for other survivors.\n\nSome tried to "
           "build vessels that could fly. Some tried to find a way to feed themselves. Some groups succeeded, some "
           "failed.",
           "Ті, хто лишився живий, почали гуртуватися й шукати інших уцілілих.\n\nОдні намагалися будувати судна, "
           "здатні літати. Інші шукали, як себе прогодувати. Комусь пощастило, комусь ні.",
           "Те, кто остался жив, начали собираться в группы и искать других уцелевших.\n\nОдни пытались строить суда, "
           "способные летать. Другие искали, как прокормиться. Кому-то повезло, кому-то нет."),
    "s4": ("But every month made it clearer: whatever we did, we wouldn't last long.\n\nCrops here grow too slowly to "
           "feed even a percent of the people there once were. And the water became less safe to drink with every "
           "day. We were not optimistic.",
           "Та з кожним місяцем ставало ясніше: хоч що роби, довго ми не протягнемо.\n\nВрожай тут росте надто "
           "повільно, щоб прогодувати хоч відсоток колишніх людей. А вода щодня ставала небезпечнішою. Оптимізму "
           "в нас не було.",
           "Но с каждым месяцем становилось яснее: что ни делай, долго мы не протянем.\n\nУрожай здесь растёт слишком "
           "медленно, чтобы прокормить хоть процент прежних людей. А вода с каждым днём становилась опаснее. "
           "Оптимизма у нас не было."),
    "h2": ("The mage", "Маг", "Маг"),
    "s5": ("Then some mage said it was possible to break through space itself, and ask for help from the people of a "
           "world that is not our own.\n\nHis speech was hard to understand. The idea still sounded impossible.",
           "Тоді якийсь маг сказав, що можна пробити сам простір і попросити допомоги в людей зі світу, який не "
           "наш.\n\nГоворив він так, що важко було зрозуміти. Та ідея однаково здавалася неможливою.",
           "Тогда какой-то маг сказал, что можно пробить само пространство и попросить помощи у людей из мира, который "
           "не наш.\n\nГоворил он так, что трудно было понять. Но идея всё равно казалась невозможной."),
    "s6": ("All research into magic capable of that comes to the same end: to do it even once would take more energy "
           "than any of the best mages could produce by themselves.",
           "Усі дослідження магії, здатної на таке, сходяться на одному: щоб зробити це бодай раз, треба більше "
           "енергії, ніж здатен створити самотужки будь-хто з найкращих магів.",
           "Все исследования магии, способной на такое, сходятся в одном: чтобы сделать это хотя бы раз, нужно больше "
           "энергии, чем способен создать в одиночку любой из лучших магов."),
    "s7": ("But not so long ago, the mage said, he had worked with an interesting pair of wings, made of metal. They "
           "stored more power than any artifact he had seen before.\n\nWith that same metal, we could try to use that "
           "power for our purpose.",
           "Але не так давно, сказав маг, він працював із цікавою парою крил, зроблених із металу. Вони зберігали "
           "більше сили, ніж будь-який артефакт, який він бачив.\n\nІз тим самим металом ми могли б спробувати "
           "використати цю силу для себе.",
           "Но не так давно, сказал маг, он работал с интересной парой крыльев, сделанных из металла. Они хранили "
           "больше силы, чем любой артефакт, который он видел.\n\nС тем же металлом мы могли бы попробовать "
           "использовать эту силу для себя."),
    "s8": ("The trouble was, he didn't know the metal.\n\nHe knew only that it looked a lot like gold, and radiated "
           "light when under the sun.",
           "Біда в тому, що металу він не знав.\n\nЗнав лише, що той дуже схожий на золото й випромінює світло під "
           "сонцем.",
           "Беда в том, что металла он не знал.\n\nЗнал только, что тот очень похож на золото и излучает свет под "
           "солнцем."),
    "h3": ("The miner", "Шахтар", "Шахтёр"),
    "s9": ("Another man, not so well spoken, said it sounded like the stuff he was ordered to mine not long ago. He "
           "might find it, given some help with moving it and digging it out.\n\nBut how to refine it? No one knew. "
           "We'd find a way when we got there.",
           "Інший чоловік, не такий красномовний, сказав, що це схоже на те, що йому недавно наказали добувати. Може, "
           "він його й знайде, якщо допоможуть возити й копати.\n\nАле як його очистити? Ніхто не знав. Вирішили: "
           "дійдемо до того, тоді й придумаємо.",
           "Другой человек, не такой красноречивый, сказал, что это похоже на то, что ему недавно велели добывать. "
           "Может, он его и найдёт, если помогут возить и копать.\n\nНо как его очистить? Никто не знал. Решили: "
           "дойдём до этого, тогда и придумаем."),
    "h4": ("The ore", "Руда", "Руда"),
    "s10": ("A long time passed. Ships went out for ore and came back, some with something on board, some "
            "empty-handed.\n\nWe tried to make the ore into ingots, and then to refine those. The metal still didn't "
            "look like the one the mage once worked with.",
            "Минуло багато часу. Кораблі ходили по руду й верталися: хто з чимось на борту, хто з порожніми "
            "руками.\n\nМи пробували робити з руди злитки, а тоді очищувати їх. Метал однаково не був схожий на той, "
            "з яким колись працював маг.",
            "Прошло много времени. Корабли уходили за рудой и возвращались: кто с чем-то на борту, кто с пустыми "
            "руками.\n\nМы пробовали делать из руды слитки, а потом очищать их. Металл всё равно не был похож на тот, "
            "с которым когда-то работал маг."),
    "h5": ("The vessel", "Вмістилище", "Вместилище"),
    "s11": ("We decided to start on the vessel for our message. The way there would hardly be easy or fast.\n\nThe way "
            "magic works in our dimension, sending a human was not an option.",
            "Ми вирішили взятися за вмістилище для послання. Шлях туди навряд чи буде легким чи швидким.\n\nЗ "
            "огляду на те, як діє магія в нашому вимірі, посилати людину було не можна.",
            "Мы решили взяться за вместилище для послания. Путь туда вряд ли будет лёгким или быстрым.\n\nИз-за того, "
            "как действует магия в нашем измерении, посылать человека было нельзя."),
    "s11b": ("Over small distances it can move you, and it saves time. But you still pass through a tunnel, and the "
             "farther the two points, the longer it is. Between dimensions it had to be far longer, and anything could "
             "go wrong on the way.\n\nSo we settled on a sword, of the metal we still had not fully refined.",
             "На малі відстані вона переносить і береже час. Та все одно йдеш крізь тунель, і що далі точки одна від "
             "одної, то він довший. Між вимірами він мав бути куди довший, і в дорозі могло статися що завгодно.\n\n"
             "Тож зупинилися на мечі з металу, який так і не очистили до кінця.",
             "На малые расстояния она переносит и бережёт время. Но всё равно идёшь сквозь тоннель, и чем дальше точки, "
             "тем он длиннее. Между измерениями он был бы куда длиннее, и в пути могло случиться что угодно.\n\n"
             "Так что остановились на мече из металла, который так и не очистили до конца."),
    "s12": ("This is how it looked:", "Ось який він був:", "Вот каким он был:"),
    "s12.cap": ("The small one is me. A smaller sword would fit me better.",
                "Маленький — то я. Мені б і меч менший.",
                "Маленький — это я. Мне бы и меч поменьше."),
    "s13": ("We put a note in its handle and hung it upright on chains, above the hole left of a small lake. There it "
            "stayed, until the day we had set.",
            "У руків'я ми поклали записку, а меч підвісили сторч на ланцюгах над ямою, що лишилася від озерця. Там він "
            "і чекав призначеного дня.",
            "В рукоять мы вложили записку, а меч подвесили отвесно на цепях над ямой, оставшейся от озерца. Там он и "
            "ждал назначенного дня."),
    "h6": ("Half a week later", "За пів тижня", "Через полнедели"),
    "s14": ("At first the sword was brown, and seemed to hold less energy than the dirt we were standing on. Half a "
            "week later it shone as bright as a sun.\n\nI still don't understand what exactly happened to it. But it "
            "didn't matter.",
            "Спершу меч був бурий, і здавалося, енергії в ньому менше, ніж у землі в нас під ногами. А за пів тижня "
            "він сяяв яскраво, мов сонце.\n\nЯ й досі не розумію, що саме з ним сталося. Та це було не важливо.",
            "Сперва меч был бурым, и казалось, энергии в нём меньше, чем в земле у нас под ногами. А через полнедели "
            "он сиял ярко, как солнце.\n\nЯ до сих пор не понимаю, что именно с ним произошло. Но это было не важно."),
    "h7": ("The day", "Той день", "Тот день"),
    "s15": ("We destroyed the chains, and the sword fell into the hole. It fell to the very bottom of the island, and "
            "stopped...\n\nFor a minute nothing happened. Only the crackling, getting louder and louder.",
            "Ми знищили ланцюги, і меч упав у яму. Долетів до самого дна острова й зупинився...\n\nЦілу хвилину "
            "нічого не відбувалося. Тільки тріск, дедалі гучніший і гучніший.",
            "Мы уничтожили цепи, и меч упал в яму. Долетел до самого дна острова и остановился...\n\nЦелую минуту "
            "ничего не происходило. Только треск, всё громче и громче."),
    "s16": ("And then the sword broke through, and a rift appeared right where its blade was pointing.",
            "А тоді меч пробився, і там, куди вказувало його лезо, з'явився розлом.",
            "А потом меч пробился, и там, куда указывало его лезвие, появился разлом."),
    "s16b": ("The sword was gone. We started to wait.", "Меч зник. Ми почали чекати.", "Меч исчез. Мы начали ждать."),
    "h8": ("The wait", "Чекання", "Ожидание"),
    "s17": ("A day passed. Then two. Then a week. Then a month. People started losing hope.\n\nA year passed. People "
            "even began to forget about the idea.\n\nFive years passed. Half the faces I remember are gone.",
            "Минув день. Потім два. Потім тиждень. Потім місяць. Люди почали втрачати надію.\n\nМинув рік. Люди навіть "
            "почали забувати про ту ідею.\n\nМинуло п'ять років. Половини облич, які я пам'ятаю, уже нема.",
            "Прошёл день. Потом два. Потом неделя. Потом месяц. Люди начали терять надежду.\n\nПрошёл год. Люди даже "
            "начали забывать о той идее.\n\nПрошло пять лет. Половины лиц, которые я помню, уже нет."),
    "h9": ("Ten years", "Десять років", "Десять лет"),
    "s18": ("I'm the only known survivor of the calamity that happened to the people of this land.\n\nAnd I won't live "
            "much longer. The food has almost run out, and the water is more like poison.",
            "Я єдиний відомий уцілілий у катастрофі, що спіткала людей цієї землі.\n\nІ мені вже недовго. Їжа майже "
            "скінчилася, а вода більше схожа на отруту.",
            "Я единственный известный уцелевший в катастрофе, что постигла людей этой земли.\n\nИ мне уже недолго. Еда "
            "почти кончилась, а вода больше похожа на яд."),
    "s19": ("I guess it's the end of our civilization. When anyone comes, there will be no one to rescue...\n\nI don't "
            "want to end on a sad note. So let me tell you a joke.",
            "Мабуть, це кінець нашої цивілізації. Коли хтось прийде, рятувати вже не буде кого...\n\nНе хочу "
            "закінчувати на сумному. Тож розповім вам анекдот.",
            "Наверное, это конец нашей цивилизации. Когда кто-нибудь придёт, спасать будет уже некого...\n\nНе хочу "
            "заканчивать на грустном. Так что расскажу вам анекдот."),
    "s20": ("A miner, a mage and a cook are stuck on one island. The miner says: \"I'll dig us out.\" The mage says: "
            "\"I'll fly us out.\" The cook looks at them both, stirs his pot and sa",
            "Застрягли на острові шахтар, маг і кухар. Шахтар каже: «Я нас викопаю». Маг каже: «Я нас винесу "
            "в небо». Кухар глянув на обох, помішав у казані й ка",
            "Застряли на острове шахтёр, маг и повар. Шахтёр говорит: «Я нас выкопаю». Маг говорит: «Я нас унесу "
            "по небу». Повар глянул на обоих, помешал в котле и гов"),
}

# The four books are not volumes of one work: each was written by someone else and tells its own
# part of why the world broke. Their names (also the items' names) and who wrote them (the item
# tooltip).
NAMES = {1: ("Research Log", "Журнал досліджень", "Журнал исследований"),
         2: ("Mage's Notes", "Нотатки мага", "Заметки мага"),
         3: ("Miner's Notebook", "Записник шахтаря", "Записная книжка шахтёра"),
         4: TEXT4["title"]}
AUTHORS = {1: ("Kept by a scientist in the hills", "Вів науковець із пагорбів", "Вёл учёный с холмов"),
           2: ("The last chapter of a great mage's notes", "Останній розділ нотаток великого мага",
               "Последняя глава записей великого мага"),
           3: ("Lower solarium seam, third crew", "Нижній солярієвий пласт, третя бригада",
               "Нижний солярийный пласт, третья бригада"),
           4: ("Left for the people who came to help", "Залишені людям, які прийшли на допомогу",
               "Оставлены людям, которые пришли на помощь")}
# The note from the rift sword's handle: one sheet ("single"), no title. Where the people's name stood
# there is a hole, burnt right through the sheet (lore_note, tools/make_lore_book.py): the line "who" must
# come out beside it, so "n1" takes three lines in every language (checked below).
# Written in a hurry: only the first words with some care ("note_calm"), the rest a scrawl.
V0 = [[("text", "n1", {"hand": "note_calm"}), ("gap", 3), ("text", "who"), ("gap", 4), ("text", "n2"), ("learn", "note")],
      # Its back, in the mage's hand and violet ink (as book 2), for who turns it over once it can be read.
      # The hole is at the left here, the spell's sigil beside it.
      [("learn", "note"), ("overlay", "note_sigil", 72, 2, 58, 58), ("gap", 64),
       ("text", "back", {"ink": "#2E1F4A", "hand": "mage"})]]
TEXT0 = {
    "back": ("Oh, and the reason you understand our tongue, at least in writing: I cast a spell on it.",
             "О, і причина, чому ви розумієте нашу мову, принаймні на письмі: я наклав на неї чари.",
             "Ах да, и причина, по которой вы понимаете наш язык, хотя бы на письме: я наложил на него чары."),
    "n1": ("People of this world, we need your help.\nWe are",
           "Люди цього світу, нам потрібна ваша допомога.\nМи",
           "Люди этого мира, нам нужна ваша помощь.\nМы"),
    "who": ("the people of", "народ землі", "народ земли"),
    "n2": ("and we sent this sword to find help. We need food, and a new place to call home.\nWe were caught in the "
           "calamity that raised our earth into the sky.\nPlease, find a way to reach us. We are waiting for you.",
           "і послали цей меч по допомогу. Нам потрібні їжа й нове місце, яке назвемо домом.\nНас спіткала катастрофа, "
           "що підняла нашу землю в небо.\nБудь ласка, знайдіть шлях до нас. Ми чекаємо.",
           "и послали этот меч за помощью. Нам нужны еда и новое место, которое назовём домом.\nНас постигла "
           "катастрофа, поднявшая нашу землю в небо.\nПрошу, найдите путь к нам. Мы ждём вас."),
}
# The written books: their pages and their text (0 is the note).
BOOKS = {0: (V0, TEXT0), 1: (V1, TEXT), 2: (V2, TEXT2), 3: (V3, TEXT3), 4: (V4, TEXT4)}
SINGLE = {0}
# The closed book, shown alone before the first opening: its name is there, not on a page. Book 2 has lost
# its cover. A book with a cover starts with the inside of it, on the left: the first of its "pages"; so
# the numbers printed on the pages are one less than those used here, in LEARN_PAGES and in lore/Lore.java.
COVERS = {1: ("lore_log_cover", {"ink": "#4A3C2C", "heading": "#2E2A22"},
              [("gap", 16), ("title", "title"), ("gap", 6), ("text", "subtitle", {"center": True})]),
          3: ("lore_miner_cover", {"ink": "#D8C6A4", "heading": "#E6D6B4"}, [("gap", 34), ("title", "title")]),
          4: ("lore_survivor_cover", {"ink": "#EADFC8", "heading": "#F0E6D0"}, [("gap", 1), ("title", "title")])}
# Openings (0-based, the cover not counted) with a background of their own.
OPENINGS = {0: {1: "lore_note_back"}, 1: {0: "lore_log_front", 12: "lore_log_end", 13: "lore_log_end"},
            2: {0: "lore_mage_first"},
            3: {0: "lore_miner_front"}, 4: {0: "lore_survivor_front"}}
# Pages (1-based) with no number: insides of covers, and the leaf whose number is torn off.
UNNUMBERED = {1: [1, 26, 27, 28], 2: [1], 3: [1], 4: [1]}
# The note starts the books' advancement tree: read (kept open a few seconds, the "learn" element),
# it earns note_read.
# What the reader makes of each, in its tooltip once read to the end (Discovery#bookDone; the note once read).
COMMENTS = {0: ("A plea for help, sent across worlds", "Благання про допомогу, надіслане крізь світи",
                "Мольба о помощи, посланная сквозь миры"),
            1: ("A careful mind, page by page eaten by the metal", "Ясний розум, сторінка за сторінкою з'їдений металом",
                "Ясный ум, страница за страницей съеденный металлом"),
            2: ("The chapter breaks off. Sadly, it was never finished", "Розділ обривається. На жаль, його так і не дописали",
                "Глава обрывается. Увы, её так и не дописали"),
            3: ("Kept by a miner who lived through the calamity", "Вів шахтар, що пережив катастрофу",
                "Вёл шахтёр, переживший катастрофу"),
            4: ("The last words of a man who still believed help would come",
                "Останні слова людини, яка досі вірила, що допомога прийде",
                "Последние слова человека, который всё ещё верил, что помощь придёт")}
NOTE_NAME = ("Torn Note", "Відірвана записка", "Оторванная записка")
NOTE_SUBTITLE = ("A scrap of paper, folded many times", "Клапоть паперу, складений багато разів",
                 "Клочок бумаги, сложенный много раз")
# Book 1 is a real working notebook: grid paper scrawled over with sums (textures/gui/lore_log.png).
BACKGROUNDS = {0: "lore_note", 1: "lore_log", 2: "lore_mage", 3: "lore_miner", 4: "lore_survivor"}
# Each writer's hand (see LoreBookScreen; the fonts from tools/make_hand_fonts.py, whose TIGHT matches "tight"
# here). The scientist writes in the game's own font. The mage, a flowing curly cursive; the miner, taught by
# no one, uneven print that wanders and changes size (and he misspells and crosses out, in TEXT3); the last
# survivor, a loose hand, a little faint, every line sagging as his hand tires; the note, scrawled in a hurry, leaning,
# climbing, the letters thrown apart.
HANDS = {
    "mage": {"font": "shatteredislands:hand_mage", "tight": 1.34, "jitter": 0.2},
    "miner": {"font": "shatteredislands:hand_miner", "tight": 0.34, "jitter": 0.95, "size": 0.12, "spread": 0.45},
    "survivor": {"font": "shatteredislands:hand_survivor", "tight": 0.67, "jitter": 0.3, "sag": 3, "fade": 0.2,
                 "spread": 0.3},
    "note": {"font": "shatteredislands:hand_note", "tight": 1.0, "jitter": 0.55, "slant": 0.22, "drift": 1.6,
             "spread": 0.35},
    "note_calm": {"font": "shatteredislands:hand_note", "tight": 1.0, "jitter": 0.25, "slant": 0.1, "drift": 0.4},
}
BOOK_HANDS = {0: "note", 2: "mage", 3: "miner", 4: "survivor"}
# Book 2 is the end of a big book: its pages are numbered on from those torn out.
NUMBER_OFFSET = {2: 185}
# Book 2 is written in a mage's violet ink.
INKS = {2: {"ink": "#2E1F4A", "heading": "#4B2C7A", "faded": "#76668A"},
        3: {"ink": "#3A3A42", "heading": "#26262E", "faded": "#74747C"},
        4: {"ink": "#33302C", "heading": "#5C2F22", "faded": "#7C7466"}}


def element(e, volume):
    """The JSON of one layout element."""
    v = P + f"volume_{volume}."
    kind = e[0]
    if kind == "only":
        out = element(e[2], volume)
        out["only"] = e[1]
        return out
    if kind == "title":
        return {"title": v + e[1]}
    if kind == "log":
        return {"log": str(e[1]), "day": e[2]}
    if kind == "text":
        out = {"text": v + e[1]}
        out.update(e[2] if len(e) > 2 else {})
        if "hand" in out:
            out["hand"] = HANDS[out["hand"]]
        return out
    if kind == "gap":
        return {"gap": e[1]}
    if kind == "learn":
        return {"learn": e[1]}
    if kind == "image":
        out = {"image": "lore/" + e[1], "width": e[2], "height": e[3]}
        if e[4]:
            out["labels"] = [{"text": P + l, "x": x, "y": y, "align": a} for l, x, y, a in e[4]]
        if e[5]:
            out["caption"] = v + e[5]
        return out
    if kind == "leaf":
        return {"leaf": "lore/" + e[1], "beneath": e[2]}
    if kind == "recipe":
        return {"recipe": "wings"}
    if kind == "heading":
        return {"heading": v + e[1]}
    if kind == "grid":
        return {"grid": e[1], "result_enchantment": e[2]}
    if kind == "overlay":
        out = {"overlay": "lore/" + e[1], "x": e[2], "y": e[3], "width": e[4], "height": e[5]}
        if len(e) > 6 and e[6]:
            out["after_text" if e[6] == "after_text" else "relative"] = True
        return out
    raise ValueError(e)


# ---------------------------------------------------------------- fit check, mirroring LoreBookScreen

PAGE_W, HEIGHT, LINE = 132, 164, 10


def width_of(text, widths):
    w, i = 0, 0
    while i < len(text):
        if text[i] == "§":
            i += 2
            continue
        w += widths.get(text[i], 6)
        i += 1
    return w


def wrap(text, width, widths):
    lines = []
    for para in text.split("\n"):
        line = ""
        for word in para.split(" "):
            candidate = word if not line else line + " " + word
            if width_of(candidate, widths) <= width:
                line = candidate
            else:
                lines.append(line)
                line = word
        lines.append(line)
    return lines


def height(e, lang, widths, text):
    i = LANGS.index(lang)
    kind = e[0]
    if kind == "only":
        return height(e[2], lang, widths, text)
    if kind == "gap":
        return e[1]
    if kind in ("learn", "leaf"):
        return 0
    if kind == "title":
        return int(len(wrap(text[e[1]][i], int(PAGE_W / 1.5), widths)) * LINE * 1.5) + 4
    if kind in ("log", "heading"):
        return LINE + 4
    if kind == "text":
        scale = e[2].get("scale", 1) if len(e) > 2 else 1
        return len(wrap(text[e[1]][i], PAGE_W // scale, widths)) * LINE * scale + 3
    if kind == "image":
        h = e[3] + 2
        if e[5]:
            h += len(wrap(text[e[5]][i], PAGE_W, widths)) * LINE
        return h + 3
    if kind in ("recipe", "grid"):
        return 3 * 18 + 4
    if kind == "overlay":
        return 0
    raise ValueError(e)


def hand_widths(widths):
    """Each hand's glyph widths (tools/make_hand_fonts.py), falling back on the game's font as the hands do."""
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fonts", "hand_widths.json")
    with open(path, encoding="utf-8") as f:
        hands = json.load(f)
    out = {None: widths}
    for name, spec in HANDS.items():
        own = hands[spec["font"].split(":hand_")[1]]
        out[name] = {**widths, **own} if widths else own
    return out


def element_hand(e, vol):
    inner = e[2] if e[0] == "only" else e
    if inner[0] == "text" and len(inner) > 2 and "hand" in inner[2]:
        return inner[2]["hand"]
    return BOOK_HANDS.get(vol)


def check(default_widths):
    problems = 0
    by_hand = hand_widths(default_widths)
    for vol, (pages, text) in BOOKS.items():
        for lang in LANGS:
            i = LANGS.index(lang)
            for n, page in enumerate(pages, 1):
                for variant in ("create", "no_create"):
                    total = sum(height(e, lang, by_hand[element_hand(e, vol)], text) for e in page
                                if e[0] != "only" or e[1] == variant)
                    if total > HEIGHT:
                        print(f"  book {vol} {lang} page {n} ({variant}): {total} px, {total - HEIGHT} too tall")
                        problems += 1
                for e in page:
                    inner = e[2] if e[0] == "only" else e
                    widths = by_hand[element_hand(e, vol)]
                    if inner[0] == "image":
                        for label, x, y, align in inner[4]:
                            w = width_of(COMMON[label][i] if label in COMMON else label, widths)
                            left = x - (w / 2 if align == "center" else w if align == "right" else 0)
                            offset = (PAGE_W - inner[2]) / 2
                            if left + offset < -4 or left + w + offset > PAGE_W + 4:
                                print(f"  book {vol} {lang} page {n}: label {label} runs off the page")
                                problems += 1
    for vol, most in ((1, 106), (3, 120), (4, 50)):   # the room on each cover, above what is drawn on it
        for lang in LANGS:
            total = sum(height(e, lang, default_widths, BOOKS[vol][1]) for e in COVERS[vol][2])
            if total > most:
                print(f"  book {vol} {lang} cover: {total} px, {total - most} too tall")
                problems += 1
    for i, lang in enumerate(LANGS):   # the hole in the note is beside the line after these three
        lines = len(wrap(TEXT0["n1"][i], PAGE_W, by_hand["note_calm"]))
        if lines != 3 or width_of(TEXT0["who"][i], by_hand["note"]) > 68:
            print(f"  note {lang}: n1 takes {lines} lines, not 3, or the line by the hole runs into it")
            problems += 1
    print("fit check:", "all pages fit" if problems == 0 else f"{problems} problems")


def check_learn_pages():
    """Every teaching page is where lore/Lore.java (and the server) expects it."""
    found = {}
    for vol, (pages, _) in BOOKS.items():
        for n, page in enumerate(pages, 1):
            for e in page:
                if e[0] == "learn":
                    found.setdefault(e[1], (vol, n))
    assert found == LEARN_PAGES, f"teaching pages moved: {found}, expected {LEARN_PAGES}"
    lore_java = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "java", "com", "example",
                             "shatteredislands", "lore/Lore.java")
    with open(lore_java, encoding="utf-8") as f:
        java = f.read()
    for what, constant in LEARN_CONSTANTS.items():
        assert f"{constant} = {LEARN_PAGES[what][1]}" in java, f"Lore.{constant} should be {LEARN_PAGES[what][1]}"


def main():
    check_learn_pages()
    lore_dir = os.path.join(ROOT, "lore")
    os.makedirs(lore_dir, exist_ok=True)
    books = {vol: [[element(e, vol) for e in page] for page in pages] for vol, (pages, _) in BOOKS.items()}
    for vol, pages in books.items():
        with open(os.path.join(lore_dir, f"volume_{vol}.json"), "w", encoding="utf-8") as f:
            book = {"background": BACKGROUNDS[vol]} if vol in BACKGROUNDS else {}
            book.update(INKS.get(vol, {}))
            if vol in BOOK_HANDS:
                book["hand"] = HANDS[BOOK_HANDS[vol]]
            if vol in NUMBER_OFFSET:
                book["number_offset"] = NUMBER_OFFSET[vol]
            if vol in UNNUMBERED and vol not in COVERS:
                book["unnumbered"] = UNNUMBERED[vol]
            if vol in SINGLE:
                book["single"] = True
            if vol in COVERS:
                background, inks, elements = COVERS[vol]
                book["cover"] = {"background": background, **inks, "elements": [element(e, vol) for e in elements]}
                book["unnumbered"] = UNNUMBERED[vol]
            if vol in OPENINGS:
                book["openings"] = {str(n): name for n, name in OPENINGS[vol].items()}
            book["pages"] = pages
            json.dump(book, f, indent=2, ensure_ascii=False)
            f.write("\n")

    for i, lang in enumerate(LANGS):
        path = os.path.join(ROOT, "lang", lang + ".json")
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
        data = {k: v for k, v in data.items() if not k.startswith(P)}
        for key, texts in COMMON.items():
            data[P + key] = texts[i]
        for vol in range(1, 5):
            data[P + f"volume_{vol}.subtitle"] = AUTHORS[vol][i]
            data[f"item.shatteredislands.shattered_chronicle_{vol}"] = NAMES[vol][i]
        for vol, (_, texts_of) in BOOKS.items():
            for key, texts in texts_of.items():
                data[P + f"volume_{vol}." + key] = texts[i]
        data[P + "volume_0.subtitle"] = NOTE_SUBTITLE[i]
        for vol, texts in COMMENTS.items():
            data[P + f"volume_{vol}.comment"] = texts[i]
        data["item.shatteredislands.shattered_note"] = NOTE_NAME[i]
        with open(path, "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2, ensure_ascii=False)
            f.write("\n")
    print("wrote", len(books), "books and", len(TEXT) + len(COMMON), "texts per language")

    widths = {}
    if "--widths" in sys.argv:
        with open(sys.argv[sys.argv.index("--widths") + 1], encoding="utf-8") as f:
            widths = json.load(f)
        widths.setdefault(" ", 4)
    check(widths)


if __name__ == "__main__":
    main()

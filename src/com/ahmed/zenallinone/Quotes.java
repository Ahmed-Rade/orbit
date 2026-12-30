package com.ahmed.zenallinone;

/**
 * Built-in quote collection. Each entry:
 * {textEn, authorEn, textAr, authorAr, type, reference}; category in CATS.
 * TODO_AR = Arabic not written yet (English is shown instead). Never
 * machine-translate Qur'an/hadith: paste the verified original Arabic.
 * Favorites are stored by index, so entries are append-only: never reorder,
 * insert, or remove — new quotes go at the end of ALL and CATS together.
 * Indices 0-134 are the original v2 library, unchanged.
 * Indices 135-209 are the v3 expansion (Islamic total 78, unchanged in v4).
 * Indices 210-259 are the v4 balance pass: Love + Humor are new
 * categories and Life/Wisdom/Motivation grow, so Islamic is no longer
 * over a third of the library. Append-only throughout: favorites and
 * quote-of-the-day (see QOTD_POOL) are unaffected by growth.
 * Indices 260-319 are v5: 40 Islamic, 4 each Wisdom/Life/Motivation/Love/Humor.
 */
public final class Quotes {
    private Quotes() {}

    public static final int EN = 0, AUTHOR_EN = 1, AR = 2, AUTHOR_AR = 3,
            TYPE = 4, REF = 5;
    public static final String QURAN = "quran", HADITH = "hadith",
            OTHER = "other";
    /** TODO: Arabic pending; falls back to the English field. */
    private static final String TODO_AR = null;

    public static final String[][] ALL = {
        {"The only way to do great work is to love what you do.", "Steve Jobs", "الطريقة الوحيدة لإنجاز عمل عظيم هي أن تحب ما تعمل.", "ستيف جوبز", OTHER, ""},
        {"In the middle of difficulty lies opportunity.", "Albert Einstein", "في قلب الصعوبة تكمن الفرصة.", "ألبرت أينشتاين", OTHER, ""},
        {"It always seems impossible until it's done.", "Nelson Mandela", "يبدو الأمر دائمًا مستحيلًا إلى أن يتحقق.", "نيلسون مانديلا", OTHER, ""},
        {"Whether you think you can or you think you can't, you're right.", "Henry Ford", "سواء ظننت أنك تستطيع أو ظننت أنك لا تستطيع، فأنت على حق.", "هنري فورد", OTHER, ""},
        {"The best time to plant a tree was 20 years ago. The second best time is now.", "Chinese Proverb", "أفضل وقت لغرس شجرة كان قبل عشرين عامًا، وثاني أفضل وقت هو الآن.", "مثل صيني", OTHER, ""},
        {"Do what you can, with what you have, where you are.", "Theodore Roosevelt", "افعل ما تستطيع، بما لديك، حيث أنت.", "ثيودور روزفلت", OTHER, ""},
        {"Simplicity is the ultimate sophistication.", "Leonardo da Vinci", "البساطة هي غاية الرقي.", "ليوناردو دا فينشي", OTHER, ""},
        {"What we achieve inwardly will change outer reality.", "Plutarch", "ما نحققه في دواخلنا يغيّر الواقع من حولنا.", "بلوتارخ", OTHER, ""},
        {"The mind is not a vessel to be filled, but a fire to be kindled.", "Plutarch", "العقل ليس وعاءً يُملأ، بل نارٌ تُوقَد.", "بلوتارخ", OTHER, ""},
        {"He who has a why to live can bear almost any how.", "Friedrich Nietzsche", "من كان لديه «لماذا» يعيش من أجلها، استطاع أن يحتمل أي «كيف» تقريبًا.", "فريدريك نيتشه", OTHER, ""},
        {"That which does not kill us makes us stronger.", "Friedrich Nietzsche", "ما لا يقتلنا يجعلنا أقوى.", "فريدريك نيتشه", OTHER, ""},
        {"Life is really simple, but we insist on making it complicated.", "Confucius", "الحياة بسيطة حقًا، لكننا نصرّ على تعقيدها.", "كونفوشيوس", OTHER, ""},
        {"It does not matter how slowly you go as long as you do not stop.", "Confucius", "لا يهم كم تسير ببطء ما دمت لا تتوقف.", "كونفوشيوس", OTHER, ""},
        {"Our life is what our thoughts make it.", "Marcus Aurelius", "حياتنا هي ما تصنعه أفكارنا.", "ماركوس أوريليوس", OTHER, ""},
        {"You have power over your mind — not outside events. Realize this, and you will find strength.", "Marcus Aurelius", "لك سلطان على عقلك لا على الأحداث من خارجك. أدرك هذا تجد القوة.", "ماركوس أوريليوس", OTHER, ""},
        {"The soul becomes dyed with the color of its thoughts.", "Marcus Aurelius", "تصطبغ النفس بلون أفكارها.", "ماركوس أوريليوس", OTHER, ""},
        {"Waste no more time arguing what a good man should be. Be one.", "Marcus Aurelius", "لا تُضِع مزيدًا من الوقت في الجدال حول ما ينبغي أن يكون عليه الإنسان الصالح، بل كن أنت ذلك الإنسان.", "ماركوس أوريليوس", OTHER, ""},
        {"We suffer more often in imagination than in reality.", "Seneca", "نعاني في خيالنا أكثر مما نعاني في الواقع.", "سينيكا", OTHER, ""},
        {"Luck is what happens when preparation meets opportunity.", "Seneca", "الحظ هو ما يحدث حين يلتقي الاستعداد بالفرصة.", "سينيكا", OTHER, ""},
        {"It is not the man who has too little, but the man who craves more, that is poor.", "Seneca", "ليس الفقير من يملك القليل، بل من يشتهي المزيد.", "سينيكا", OTHER, ""},
        {"No man is free who is not master of himself.", "Epictetus", "ليس حرًّا من لا يملك زمام نفسه.", "إبكتيتوس", OTHER, ""},
        {"First say to yourself what you would be; and then do what you have to do.", "Epictetus", "قل لنفسك أولًا ماذا تريد أن تكون، ثم افعل ما عليك فعله.", "إبكتيتوس", OTHER, ""},
        {"The impediment to action advances action. What stands in the way becomes the way.", "Marcus Aurelius", "ما يعيق العمل يدفع العمل قُدُمًا، وما يقف في الطريق يصير هو الطريق.", "ماركوس أوريليوس", OTHER, ""},
        {"Knowing yourself is the beginning of all wisdom.", "Aristotle", "معرفة نفسك بداية كل حكمة.", "أرسطو", OTHER, ""},
        {"We are what we repeatedly do. Excellence, then, is not an act, but a habit.", "Aristotle", "نحن ما نفعله مرارًا؛ فالتميّز إذن ليس فعلًا بل عادة.", "أرسطو", OTHER, ""},
        {"The unexamined life is not worth living.", "Socrates", "الحياة التي لا تُمحَّص لا تستحق أن تُعاش.", "سقراط", OTHER, ""},
        {"I know that I know nothing.", "Socrates", "أعرف أنني لا أعرف شيئًا.", "سقراط", OTHER, ""},
        {"Imagination is more important than knowledge.", "Albert Einstein", "الخيال أهم من المعرفة.", "ألبرت أينشتاين", OTHER, ""},
        {"Life is like riding a bicycle. To keep your balance, you must keep moving.", "Albert Einstein", "الحياة كركوب الدراجة، لكي تحافظ على توازنك عليك أن تستمر في الحركة.", "ألبرت أينشتاين", OTHER, ""},
        {"Stay hungry, stay foolish.", "Steve Jobs", "ابقَ جائعًا، ابقَ أحمق.", "ستيف جوبز", OTHER, ""},
        {"Innovation distinguishes between a leader and a follower.", "Steve Jobs", "الابتكار هو ما يميّز القائد من التابع.", "ستيف جوبز", OTHER, ""},
        {"The future depends on what you do today.", "Mahatma Gandhi", "المستقبل يتوقف على ما تفعله اليوم.", "المهاتما غاندي", OTHER, ""},
        {"Be the change that you wish to see in the world.", "Mahatma Gandhi", "كن أنت التغيير الذي تتمنى أن تراه في العالم.", "المهاتما غاندي", OTHER, ""},
        {"In a gentle way, you can shake the world.", "Mahatma Gandhi", "بأسلوب لطيف، يمكنك أن تهزّ العالم.", "المهاتما غاندي", OTHER, ""},
        {"Darkness cannot drive out darkness; only light can do that.", "Martin Luther King Jr.", "الظلام لا يطرد الظلام، النور وحده يستطيع ذلك.", "مارتن لوثر كينغ الابن", OTHER, ""},
        {"The time is always right to do what is right.", "Martin Luther King Jr.", "الوقت مناسب دائمًا لفعل الصواب.", "مارتن لوثر كينغ الابن", OTHER, ""},
        {"Obstacles are those frightful things you see when you take your eyes off your goal.", "Henry Ford", "العقبات هي تلك الأشياء المخيفة التي تراها حين تحوّل عينيك عن هدفك.", "هنري فورد", OTHER, ""},
        {"Quality means doing it right when no one is looking.", "Henry Ford", "الجودة أن تُتقن العمل حين لا يراك أحد.", "هنري فورد", OTHER, ""},
        {"Alone we can do so little; together we can do so much.", "Helen Keller", "وحدنا لا نستطيع إلا القليل، ومعًا نستطيع الكثير.", "هيلين كيلر", OTHER, ""},
        {"The best and most beautiful things in the world cannot be seen or even touched — they must be felt with the heart.", "Helen Keller", "أفضل الأشياء في العالم وأجملها لا تُرى ولا تُلمس، بل يجب أن تُحَسّ بالقلب.", "هيلين كيلر", OTHER, ""},
        {"It is during our darkest moments that we must focus to see the light.", "Aristotle Onassis", "في أحلك لحظاتنا يجب أن نركّز لنرى النور.", "أرسطو أوناسيس", OTHER, ""},
        {"Try to be a rainbow in someone's cloud.", "Maya Angelou", "حاول أن تكون قوس قزح في غيمة أحدهم.", "مايا أنجيلو", OTHER, ""},
        {"There is no greater agony than bearing an untold story inside you.", "Maya Angelou", "لا عذاب أشد من أن تحمل في داخلك قصة لم تُروَ.", "مايا أنجيلو", OTHER, ""},
        {"You may encounter many defeats, but you must not be defeated.", "Maya Angelou", "قد تواجه هزائم كثيرة، لكن إياك أن تنهزم.", "مايا أنجيلو", OTHER, ""},
        {"The only limit to our realization of tomorrow is our doubts of today.", "Franklin D. Roosevelt", "الحد الوحيد لما نحققه غدًا هو شكوكنا اليوم.", "فرانكلين د. روزفلت", OTHER, ""},
        {"Do one thing every day that scares you.", "Eleanor Roosevelt", "افعل كل يوم شيئًا واحدًا يخيفك.", "إليانور روزفلت", OTHER, ""},
        {"No one can make you feel inferior without your consent.", "Eleanor Roosevelt", "لا يستطيع أحد أن يُشعرك بالدونية دون موافقتك.", "إليانور روزفلت", OTHER, ""},
        {"The way to get started is to quit talking and begin doing.", "Walt Disney", "طريق البداية أن تكفّ عن الكلام وتبدأ بالعمل.", "والت ديزني", OTHER, ""},
        {"All our dreams can come true, if we have the courage to pursue them.", "Walt Disney", "يمكن لأحلامنا كلها أن تتحقق، إن امتلكنا الشجاعة للسعي وراءها.", "والت ديزني", OTHER, ""},
        {"It's kind of fun to do the impossible.", "Walt Disney", "في فعل المستحيل شيء من المتعة.", "والت ديزني", OTHER, ""},
        {"Coming together is a beginning; keeping together is progress; working together is success.", "Henry Ford", "الاجتماع بداية، والبقاء معًا تقدّم، والعمل معًا نجاح.", "هنري فورد", OTHER, ""},
        {"Happiness is not something ready made. It comes from your own actions.", "Dalai Lama", "السعادة ليست شيئًا جاهزًا، بل تنبع من أفعالك.", "الدالاي لاما", OTHER, ""},
        {"In the end, only three things matter: how much you loved, how gently you lived, and how gracefully you let go.", "Buddha", "في النهاية لا تهم إلا ثلاثة أمور: كم أحببت، وكم عشت بلطف، وكيف تخلّيت برضًا وجمال.", "بوذا", OTHER, ""},
        {"Peace comes from within. Do not seek it without.", "Buddha", "السلام ينبع من الداخل، فلا تطلبه في الخارج.", "بوذا", OTHER, ""},
        {"The mind is everything. What you think you become.", "Buddha", "العقل هو كل شيء؛ ما تفكر فيه تصير إليه.", "بوذا", OTHER, ""},
        {"Do not dwell in the past, do not dream of the future, concentrate the mind on the present moment.", "Buddha", "لا تسكن في الماضي، ولا تحلم بالمستقبل، بل ركّز ذهنك على اللحظة الحاضرة.", "بوذا", OTHER, ""},
        {"A journey of a thousand miles begins with a single step.", "Lao Tzu", "رحلة الألف ميل تبدأ بخطوة واحدة.", "لاو تزه", OTHER, ""},
        {"Nature does not hurry, yet everything is accomplished.", "Lao Tzu", "الطبيعة لا تتعجّل، ومع ذلك يُنجَز كل شيء.", "لاو تزه", OTHER, ""},
        {"He who knows others is wise; he who knows himself is enlightened.", "Lao Tzu", "من عرف الناس فهو حكيم، ومن عرف نفسه فهو مستنير.", "لاو تزه", OTHER, ""},
        {"When I let go of what I am, I become what I might be.", "Lao Tzu", "حين أتخلى عمّا أنا عليه، أصير ما يمكن أن أكونه.", "لاو تزه", OTHER, ""},
        {"The successful warrior is the average man, with laser-like focus.", "Bruce Lee", "المحارب الناجح إنسان عادي ذو تركيز حادّ كالليزر.", "بروس لي", OTHER, ""},
        {"Absorb what is useful, discard what is not, add what is uniquely your own.", "Bruce Lee", "استوعب ما هو نافع، واترك ما ليس كذلك، وأضف ما هو خاص بك وحدك.", "بروس لي", OTHER, ""},
        {"I fear not the man who has practiced 10,000 kicks once, but I fear the man who has practiced one kick 10,000 times.", "Bruce Lee", "لا أخشى من تدرّب على عشرة آلاف ركلة مرة واحدة، بل أخشى من تدرّب على ركلة واحدة عشرة آلاف مرة.", "بروس لي", OTHER, ""},
        {"If everyone is moving forward together, then success takes care of itself.", "Henry Ford", "إذا تقدّم الجميع معًا، تكفّل النجاح بنفسه.", "هنري فورد", OTHER, ""},
        {"Discipline equals freedom.", "Jocko Willink", "الانضباط هو الحرية.", "جوكو ويلينك", OTHER, ""},
        {"Motivation gets you going, but discipline keeps you growing.", "John C. Maxwell", "التحفيز يدفعك إلى الانطلاق، أما الانضباط فيبقيك في نموّ.", "جون سي. ماكسويل", OTHER, ""},
        {"You don't have to be great to start, but you have to start to be great.", "Zig Ziglar", "لا يلزمك أن تكون عظيمًا كي تبدأ، لكن يلزمك أن تبدأ كي تصير عظيمًا.", "زيغ زيغلار", OTHER, ""},
        {"What lies in our power to do, lies in our power not to do.", "Aristotle", "ما كان في وسعنا أن نفعله، ففي وسعنا كذلك ألا نفعله.", "أرسطو", OTHER, ""},
        {"The secret of getting ahead is getting started.", "Mark Twain", "سرّ التقدّم هو أن تبدأ.", "مارك توين", OTHER, ""},
        {"Twenty years from now you will be more disappointed by the things you didn't do than by the ones you did do.", "Mark Twain", "بعد عشرين عامًا ستندم على ما لم تفعله أكثر من ندمك على ما فعلته.", "مارك توين", OTHER, ""},
        {"Whenever you find yourself on the side of the majority, it is time to pause and reflect.", "Mark Twain", "كلما وجدت نفسك في صف الأغلبية، فقد حان الوقت لتتوقف وتتأمل.", "مارك توين", OTHER, ""},
        {"Courage is resistance to fear, mastery of fear — not absence of fear.", "Mark Twain", "الشجاعة مقاومة الخوف والتغلّب عليه، لا انعدامه.", "مارك توين", OTHER, ""},
        // ---- Islamic collection: Qur'an (Sahih International style) ----
        {"For indeed, with hardship [will be] ease. Indeed, with hardship [will be] ease.", "Qur'an 94:5-6", "فَإِنَّ مَعَ ٱلْعُسْرِ يُسْرًا ۝ إِنَّ مَعَ ٱلْعُسْرِ يُسْرًا", "القرآن الكريم، الشرح ٥-٦", QURAN, "94:5-6"},
        {"Allah does not charge a soul except [with that within] its capacity.", "Qur'an 2:286", "لَا يُكَلِّفُ اللَّهُ نَفْسًا إِلَّا وُسْعَهَا", "القرآن الكريم، البقرة ٢٨٦", QURAN, "2:286"},
        {"So remember Me; I will remember you. Be grateful to Me and do not deny Me.", "Qur'an 2:152", "فَٱذْكُرُونِىٓ أَذْكُرْكُمْ وَٱشْكُرُوا۟ لِى وَلَا تَكْفُرُونِ", "القرآن الكريم، البقرة ١٥٢", QURAN, "2:152"},
        {"And whoever relies upon Allah — then He is sufficient for him.", "Qur'an 65:3", "وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ", "القرآن الكريم، الطلاق ٣", QURAN, "65:3"},
        {"Unquestionably, by the remembrance of Allah hearts are assured.", "Qur'an 13:28", "أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ", "القرآن الكريم، الرعد ٢٨", QURAN, "13:28"},
        {"O you who have believed, seek help through patience and prayer. Indeed, Allah is with the patient.", "Qur'an 2:153", "يَـٰٓأَيُّهَا ٱلَّذِينَ ءَامَنُوا۟ ٱسْتَعِينُوا۟ بِٱلصَّبْرِ وَٱلصَّلَوٰةِ ۚ إِنَّ ٱللَّهَ مَعَ ٱلصَّـٰبِرِينَ", "القرآن الكريم، البقرة ١٥٣", QURAN, "2:153"},
        {"So do not weaken and do not grieve, and you will be superior if you are [true] believers.", "Qur'an 3:139", "وَلَا تَهِنُوا وَلَا تَحْزَنُوا وَأَنتُمُ الْأَعْلَوْنَ إِن كُنتُم مُّؤْمِنِينَ", "القرآن الكريم، آل عمران ١٣٩", QURAN, "3:139"},
        {"Call upon Me; I will respond to you.", "Qur'an 40:60", "ادْعُونِي أَسْتَجِبْ لَكُمْ", "القرآن الكريم، غافر ٦٠", QURAN, "40:60"},
        {"If you are grateful, I will surely increase you [in favor].", "Qur'an 14:7", "لَئِن شَكَرْتُمْ لَأَزِيدَنَّكُمْ", "القرآن الكريم، إبراهيم ٧", QURAN, "14:7"},
        {"And seek help through patience and prayer, and indeed, it is difficult except for the humbly submissive [to Allah].", "Qur'an 2:45", "وَاسْتَعِينُوا بِالصَّبْرِ وَالصَّلَاةِ ۚ وَإِنَّهَا لَكَبِيرَةٌ إِلَّا عَلَى الْخَاشِعِينَ", "القرآن الكريم، البقرة ٤٥", QURAN, "2:45"},
        {"And be patient. Indeed, Allah is with the patient.", "Qur'an 8:46", "وَاصْبِرُوا ۚ إِنَّ اللَّهَ مَعَ الصَّابِرِينَ", "القرآن الكريم، الأنفال ٤٦", QURAN, "8:46"},
        {"If Allah should aid you, no one can overcome you.", "Qur'an 3:160", "إِن يَنصُرْكُمُ اللَّهُ فَلَا غَالِبَ لَكُمْ", "القرآن الكريم، آل عمران ١٦٠", QURAN, "3:160"},
        {"And those who strive for Us — We will surely guide them to Our ways.", "Qur'an 29:69", "وَالَّذِينَ جَاهَدُوا فِينَا لَنَهْدِيَنَّهُمْ سُبُلَنَا", "القرآن الكريم، العنكبوت ٦٩", QURAN, "29:69"},
        {"So which of the favors of your Lord would you deny?", "Qur'an 55:13", "فَبِأَيِّ آلَاءِ رَبِّكُمَا تُكَذِّبَانِ", "القرآن الكريم، الرحمن ١٣", QURAN, "55:13"},
        {"And He found you lost and guided [you].", "Qur'an 93:7", "وَوَجَدَكَ ضَالًّا فَهَدَىٰ", "القرآن الكريم، الضحى ٧", QURAN, "93:7"},
        {"And when My servants ask you concerning Me — indeed I am near. I respond to the invocation of the supplicant when he calls upon Me.", "Qur'an 2:186", "وَإِذَا سَأَلَكَ عِبَادِي عَنِّي فَإِنِّي قَرِيبٌ ۖ أُجِيبُ دَعْوَةَ الدَّاعِ إِذَا دَعَانِ", "القرآن الكريم، البقرة ١٨٦", QURAN, "2:186"},
        {"Do not despair of the mercy of Allah. Indeed, Allah forgives all sins.", "Qur'an 39:53", "لَا تَقْنَطُوا مِن رَّحْمَةِ اللَّهِ ۚ إِنَّ اللَّهَ يَغْفِرُ الذُّنُوبَ جَمِيعًا", "القرآن الكريم، الزمر ٥٣", QURAN, "39:53"},
        {"And whoever fears Allah — He will make for him a way out.", "Qur'an 65:2", "وَمَن يَتَّقِ اللَّهَ يَجْعَل لَّهُ مَخْرَجًا", "القرآن الكريم، الطلاق ٢", QURAN, "65:2"},
        {"And He is with you wherever you are.", "Qur'an 57:4", "وَهُوَ مَعَكُمْ أَيْنَ مَا كُنتُمْ", "القرآن الكريم، الحديد ٤", QURAN, "57:4"},
        {"Fear not. Indeed, I am with you both; I hear and I see.", "Qur'an 20:46", "لَا تَخَافَا ۖ إِنَّنِي مَعَكُمَا أَسْمَعُ وَأَرَىٰ", "القرآن الكريم، طه ٤٦", QURAN, "20:46"},
        // ---- Islamic collection: authentic hadith ----
        {"Actions are but by intentions, and every man shall have only that which he intended.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "إنما الأعمال بالنيات، وإنما لكل امرئ ما نوى.", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Purity is half of faith, and Alhamdulillah (praise be to Allah) fills the scale.", "Prophet Muhammad ﷺ — Sahih Muslim", "الطهور شطر الإيمان، والحمد لله تملأ الميزان.", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim"},
        {"Make things easy and do not make them difficult; give glad tidings and do not repel people.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "يسروا ولا تعسروا، وبشروا ولا تنفروا.", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"The best among you are those who learn the Qur'an and teach it.", "Prophet Muhammad ﷺ — Sahih al-Bukhari", "خيركم من تعلم القرآن وعلمه.", "النبي محمد ﷺ — صحيح البخاري", HADITH, "Sahih al-Bukhari"},
        {"None of you truly believes until he loves for his brother what he loves for himself.", "Prophet Muhammad ﷺ — al-Bukhari & Muslim · Nawawi 13", "لا يؤمن أحدكم حتى يحب لأخيه ما يحب لنفسه.", "النبي محمد ﷺ — البخاري ومسلم · الأربعون النووية ١٣", HADITH, "Sahih al-Bukhari & Muslim"},
        {"The strong believer is better and more beloved to Allah than the weak believer, while there is good in both.", "Prophet Muhammad ﷺ — Sahih Muslim · Riyad as-Salihin 100", "المؤمن القوي خير وأحب إلى الله من المؤمن الضعيف، وفي كل خير.", "النبي محمد ﷺ — صحيح مسلم · رياض الصالحين ١٠٠", HADITH, "Sahih Muslim"},
        {"Whoever believes in Allah and the Last Day, let him speak good or remain silent.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "من كان يؤمن بالله واليوم الآخر فليقل خيرا أو ليصمت.", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Your smiling in the face of your brother is charity.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi", "تبسمك في وجه أخيك لك صدقة.", "النبي محمد ﷺ — جامع الترمذي", HADITH, "Jami' at-Tirmidhi"},
        {"Allah is Beautiful and He loves beauty.", "Prophet Muhammad ﷺ — Sahih Muslim", "إن الله جميل يحب الجمال.", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim"},
        // ---- Islamic collection: scholars & poets ----
        {"The wound is the place where the Light enters you.", "Rumi", "الجرح هو الموضع الذي يدخل منه النور إليك.", "جلال الدين الرومي", OTHER, ""},
        {"Yesterday I was clever, so I wanted to change the world. Today I am wise, so I am changing myself.", "Rumi", "بالأمس كنت ذكيًا فأردت أن أغيّر العالم، واليوم أنا حكيم فأنا أغيّر نفسي.", "جلال الدين الرومي", OTHER, ""},
        {"The heart is like a bird: love is its head, and fear and hope are its two wings.", "Ibn al-Qayyim", "القلب في سيره إلى الله عز وجل بمنزلة الطائر؛ فالمحبة رأسه، والخوف والرجاء جناحاه.", "ابن القيم", OTHER, ""},
        {"Knowledge without action is madness, and action without knowledge cannot be.", "Al-Ghazali", "العلم بلا عمل جنون، والعمل بغير علم لا يكون.", "أبو حامد الغزالي", OTHER, ""},
        {"My heart is at ease knowing that what was meant for me will never miss me, and that what misses me was never meant for me.", "Imam al-Shafi'i", "قلبي مطمئنّ لعلمي أن ما كُتب لي لن يفوتني، وأن ما فاتني لم يكن ليصيبني.", "الإمام الشافعي", OTHER, ""},
        {"What can my enemies do to me? My paradise and garden are in my chest; wherever I go they are with me and never leave me.", "Ibn Taymiyyah", "ما يصنع أعدائي بي؟ أنا جنتي وبستاني في صدري، إن رحت فهي معي لا تفارقني.", "ابن تيمية", OTHER, ""},
        {"The world is three days: as for yesterday, it has vanished. As for tomorrow, you may never reach it. As for today, it is yours, so work in it.", "Hasan al-Basri", "الدنيا ثلاثة أيام: أما أمس فقد ذهب بما فيه، وأما غدًا فلعلك أن لا تدركه، فاليوم لك فاعمل فيه.", "الحسن البصري", OTHER, ""},
        {"We were the most humiliated people, and Allah honoured us with Islam. If we seek honour through anything else, Allah will humiliate us again.", "Umar ibn al-Khattab", "إنا كنا أذلّ قوم فأعزّنا الله بالإسلام، فمهما نطلب العزّ بغير ما أعزّنا الله به أذلّنا الله.", "عمر بن الخطاب", OTHER, ""},
        {"Do not be a slave to others when Allah has made you free.", "Ali ibn Abi Talib", "لا تكن عبدَ غيرك وقد جعلك الله حرًّا.", "علي بن أبي طالب", OTHER, ""},
        // ---- More motivation, wisdom & life ----
        {"The best way to predict the future is to invent it.", "Alan Kay", "أفضل طريقة للتنبؤ بالمستقبل هي أن تبتكره.", "آلان كاي", OTHER, ""},
        {"Genius is one percent inspiration and ninety-nine percent perspiration.", "Thomas Edison", "العبقرية واحد بالمئة إلهام، وتسعة وتسعون بالمئة عرق وجهد.", "توماس إديسون", OTHER, ""},
        {"Nothing in life is to be feared, it is only to be understood.", "Marie Curie", "لا شيء في الحياة يدعو إلى الخوف، بل إلى الفهم فحسب.", "ماري كوري", OTHER, ""},
        {"If you want to go fast, go alone. If you want to go far, go together.", "African Proverb", "إن أردت أن تمضي سريعًا فامضِ وحدك، وإن أردت أن تمضي بعيدًا فلنمضِ معًا.", "مثل أفريقي", OTHER, ""},
        {"We are all in the gutter, but some of us are looking at the stars.", "Oscar Wilde", "كلنا غارقون في الوحل، لكنّ بعضنا يتطلّع إلى النجوم.", "أوسكار وايلد", OTHER, ""},
        {"Experience is simply the name we give our mistakes.", "Oscar Wilde", "التجربة ليست سوى الاسم الذي نطلقه على أخطائنا.", "أوسكار وايلد", OTHER, ""},
        {"When we are no longer able to change a situation, we are challenged to change ourselves.", "Viktor Frankl", "حين نعجز عن تغيير موقف ما، نُواجَه بتحدي تغيير أنفسنا.", "فيكتور فرانكل", OTHER, ""},
        {"Everything can be taken from a man but one thing: the last of the human freedoms — to choose one's attitude in any given set of circumstances.", "Viktor Frankl", "يمكن أن يُسلب الإنسان كل شيء إلا أمرًا واحدًا: آخر الحريات الإنسانية، وهي أن يختار موقفه في أي ظرف كان.", "فيكتور فرانكل", OTHER, ""},
        {"Every action you take is a vote for the type of person you wish to become.", "James Clear", "كل فعل تقوم به هو صوت تمنحه للشخص الذي تتمنى أن تكونه.", "جيمس كلير", OTHER, ""},
        {"You do not rise to the level of your goals. You fall to the level of your systems.", "James Clear", "أنت لا ترتقي إلى مستوى أهدافك، بل تهبط إلى مستوى أنظمتك.", "جيمس كلير", OTHER, ""},
        {"The happiness of your life depends upon the quality of your thoughts.", "Marcus Aurelius", "سعادة حياتك تتوقف على جودة أفكارك.", "ماركوس أوريليوس", OTHER, ""},
        {"The beginning is the most important part of the work.", "Plato", "البداية أهم جزء في العمل.", "أفلاطون", OTHER, ""},
        {"The credit belongs to the man who is actually in the arena, whose face is marred by dust and sweat and blood.", "Theodore Roosevelt", "الفضل لمن هو في قلب الحلبة حقًّا، وقد لطّخ وجهَه الغبارُ والعرقُ والدم.", "ثيودور روزفلت", OTHER, ""},
        {"If there is no struggle, there is no progress.", "Frederick Douglass", "حيث لا كفاح، لا تقدّم.", "فريدريك دوغلاس", OTHER, ""},
        {"Be kind whenever possible. It is always possible.", "Dalai Lama", "كن لطيفًا كلما أمكن، وهو ممكن دائمًا.", "الدالاي لاما", OTHER, ""},
        {"Smile, breathe, and go slowly.", "Thich Nhat Hanh", "ابتسم، وتنفّس، وامضِ على مهل.", "تيك نات هان", OTHER, ""},
        {"Your pain is the breaking of the shell that encloses your understanding.", "Khalil Gibran", "ألمك هو انكسار القشرة التي تغلّف إدراكك.", "جبران خليل جبران", OTHER, ""},
        {"It is only with the heart that one can see rightly; what is essential is invisible to the eye.", "Antoine de Saint-Exupéry", "لا يرى المرء رؤية صحيحة إلا بقلبه؛ فالجوهر لا تراه العين.", "أنطوان دو سانت إكزوبيري", OTHER, ""},
        {"What would life be if we had no courage to attempt anything?", "Vincent van Gogh", "ماذا تكون الحياة لو لم نملك الشجاعة لمحاولة أي شيء؟", "فنسنت فان غوخ", OTHER, ""},
        {"Don't count the days; make the days count.", "Muhammad Ali", "لا تَعُدَّ الأيام، بل اجعل للأيام قيمة.", "محمد علي", OTHER, ""},
        {"Rest at the end, not in the middle.", "Kobe Bryant", "استرح في النهاية، لا في منتصف الطريق.", "كوبي براينت", OTHER, ""},
        {"I've failed over and over and over again in my life. And that is why I succeed.", "Michael Jordan", "لقد فشلت مرة بعد مرة بعد مرة في حياتي، ولهذا السبب أنجح.", "مايكل جوردان", OTHER, ""},
        {"You miss 100% of the shots you don't take.", "Wayne Gretzky", "تضيع منك مئة بالمئة من التسديدات التي لا تسددها.", "واين غريتزكي", OTHER, ""},
        {"No one is useless in this world who lightens the burdens of another.", "Charles Dickens", "ليس في هذا العالم عديم النفع من يخفف أعباء غيره.", "تشارلز ديكنز", OTHER, ""},
        {"How wonderful it is that nobody need wait a single moment before starting to improve the world.", "Anne Frank", "ما أروع ألا يحتاج أحد إلى الانتظار لحظة واحدة قبل أن يشرع في تحسين العالم.", "آن فرانك", OTHER, ""},
        // ---- v3 expansion (appended only; indices 0-134 above are unchanged) ----
        // Islamic: Qur'an
        {"And We will surely test you with something of fear and hunger and a loss of wealth and lives and fruits, but give good tidings to the patient.", "Qur'an 2:155", "وَلَنَبْلُوَنَّكُم بِشَيْءٍ مِّنَ الْخَوْفِ وَالْجُوعِ وَنَقْصٍ مِّنَ الْأَمْوَالِ وَالْأَنفُسِ وَالثَّمَرَاتِ ۗ وَبَشِّرِ الصَّابِرِينَ", "القرآن الكريم، البقرة ١٥٥", QURAN, "2:155"},
        {"Sufficient for us is Allah, and [He is] the best Disposer of affairs.", "Qur'an 3:173", "حَسْبُنَا اللَّهُ وَنِعْمَ الْوَكِيلُ", "القرآن الكريم، آل عمران ١٧٣", QURAN, "3:173"},
        {"Do not grieve; indeed Allah is with us.", "Qur'an 9:40", "لَا تَحْزَنْ إِنَّ اللَّهَ مَعَنَا", "القرآن الكريم، التوبة ٤٠", QURAN, "9:40"},
        {"Indeed, no one despairs of relief from Allah except the disbelieving people.", "Qur'an 12:87", "إِنَّهُ لَا يَيْأَسُ مِن رَّوْحِ اللَّهِ إِلَّا الْقَوْمُ الْكَافِرُونَ", "القرآن الكريم، يوسف ٨٧", QURAN, "12:87"},
        {"Whoever does righteousness, whether male or female, while he is a believer — We will surely cause him to live a good life.", "Qur'an 16:97", "مَنْ عَمِلَ صَالِحًا مِّن ذَكَرٍ أَوْ أُنثَىٰ وَهُوَ مُؤْمِنٌ فَلَنُحْيِيَنَّهُ حَيَاةً طَيِّبَةً", "القرآن الكريم، النحل ٩٧", QURAN, "16:97"},
        {"There is no deity except You; exalted are You. Indeed, I have been of the wrongdoers.", "Qur'an 21:87", "لَّا إِلَٰهَ إِلَّا أَنتَ سُبْحَانَكَ إِنِّي كُنتُ مِنَ الظَّالِمِينَ", "القرآن الكريم، الأنبياء ٨٧", QURAN, "21:87"},
        {"My Lord, indeed I am, for whatever good You would send down to me, in need.", "Qur'an 28:24", "رَبِّ إِنِّي لِمَا أَنزَلْتَ إِلَيَّ مِنْ خَيْرٍ فَقِيرٌ", "القرآن الكريم، القصص ٢٤", QURAN, "28:24"},
        {"And I entrust my affair to Allah. Indeed, Allah is Seeing of [His] servants.", "Qur'an 40:44", "وَأُفَوِّضُ أَمْرِي إِلَى اللَّهِ ۚ إِنَّ اللَّهَ بَصِيرٌ بِالْعِبَادِ", "القرآن الكريم، غافر ٤٤", QURAN, "40:44"},
        {"Indeed, the most noble of you in the sight of Allah is the most righteous of you.", "Qur'an 49:13", "إِنَّ أَكْرَمَكُمْ عِندَ اللَّهِ أَتْقَاكُمْ", "القرآن الكريم، الحجرات ١٣", QURAN, "49:13"},
        {"And that there is not for man except that [good] for which he strives.", "Qur'an 53:39", "وَأَن لَّيْسَ لِلْإِنسَانِ إِلَّا مَا سَعَىٰ", "القرآن الكريم، النجم ٣٩", QURAN, "53:39"},
        {"No disaster strikes except by permission of Allah. And whoever believes in Allah — He will guide his heart.", "Qur'an 64:11", "مَا أَصَابَ مِن مُّصِيبَةٍ إِلَّا بِإِذْنِ اللَّهِ ۗ وَمَن يُؤْمِن بِاللَّهِ يَهْدِ قَلْبَهُ", "القرآن الكريم، التغابن ١١", QURAN, "64:11"},
        {"Allah will bring about, after hardship, ease.", "Qur'an 65:7", "سَيَجْعَلُ ٱللَّهُ بَعْدَ عُسْرٍ يُسْرًا", "القرآن الكريم، الطلاق ٧", QURAN, "65:7"},
        {"Your Lord has not taken leave of you, [O Muhammad], nor has He detested [you].", "Qur'an 93:3", "مَا وَدَّعَكَ رَبُّكَ وَمَا قَلَىٰ", "القرآن الكريم، الضحى ٣", QURAN, "93:3"},
        {"And your Lord is going to give you, and you will be satisfied.", "Qur'an 93:5", "وَلَسَوْفَ يُعْطِيكَ رَبُّكَ فَتَرْضَىٰ", "القرآن الكريم، الضحى ٥", QURAN, "93:5"},
        {"But perhaps you hate a thing and it is good for you; and perhaps you love a thing and it is bad for you. And Allah Knows, while you know not.", "Qur'an 2:216", "وَعَسَىٰ أَن تَكْرَهُوا شَيْئًا وَهُوَ خَيْرٌ لَّكُمْ ۖ وَعَسَىٰ أَن تُحِبُّوا شَيْئًا وَهُوَ شَرٌّ لَّكُمْ ۗ وَاللَّهُ يَعْلَمُ وَأَنتُمْ لَا تَعْلَمُونَ", "القرآن الكريم، البقرة ٢١٦", QURAN, "2:216"},
        {"And when you have decided, then rely upon Allah. Indeed, Allah loves those who rely [upon Him].", "Qur'an 3:159", "فَإِذَا عَزَمْتَ فَتَوَكَّلْ عَلَى اللَّهِ ۚ إِنَّ اللَّهَ يُحِبُّ الْمُتَوَكِّلِينَ", "القرآن الكريم، آل عمران ١٥٩", QURAN, "3:159"},
        {"Indeed, Allah will not change the condition of a people until they change what is in themselves.", "Qur'an 13:11", "إِنَّ اللَّهَ لَا يُغَيِّرُ مَا بِقَوْمٍ حَتَّىٰ يُغَيِّرُوا مَا بِأَنفُسِهِمْ", "القرآن الكريم، الرعد ١١", QURAN, "13:11"},
        {"Our Lord, give us in this world [that which is] good and in the Hereafter [that which is] good and protect us from the punishment of the Fire.", "Qur'an 2:201", "رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ", "القرآن الكريم، البقرة ٢٠١", QURAN, "2:201"},
        // Islamic: authentic hadith
        {"The most beloved deeds to Allah are those done most consistently, even if small.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "أَحَبُّ الأَعْمَالِ إِلَى اللَّهِ أَدْوَمُهَا وَإِنْ قَلَّ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Richness is not having many possessions, but richness is being content with oneself.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "لَيْسَ الغِنَى عَنْ كَثْرَةِ العَرَضِ، وَلَكِنَّ الغِنَى غِنَى النَّفْسِ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Whoever believes in Allah and the Last Day, let him honor his guest.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "مَنْ كَانَ يُؤْمِنُ بِاللَّهِ وَاليَوْمِ الآخِرِ فَلْيُكْرِمْ ضَيْفَهُ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"The upper hand is better than the lower hand; the upper hand gives and the lower hand takes.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "اليَدُ العُلْيَا خَيْرٌ مِنَ اليَدِ السُّفْلَى، فَاليَدُ العُلْيَا: هِيَ المُنْفِقَةُ، وَالسُّفْلَى: هِيَ السَّائِلَةُ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Modesty brings nothing except good.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "الحَيَاءُ لَا يَأْتِي إِلَّا بِخَيْرٍ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Allah does not look at your appearance or your wealth, but He looks at your hearts and your deeds.", "Prophet Muhammad ﷺ — Sahih Muslim", "إِنَّ اللهَ لَا يَنْظُرُ إِلَى صُوَرِكُمْ وَأَمْوَالِكُمْ، وَلَكِنْ يَنْظُرُ إِلَى قُلُوبِكُمْ وَأَعْمَالِكُمْ.", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim 2564"},
        {"The best of you are those who are best to their families, and I am the best of you to my family.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi", "خَيْرُكُمْ خَيْرُكُمْ لِأَهْلِهِ، وَأَنَا خَيْرُكُمْ لِأَهْلِي", "النبي محمد ﷺ — جامع الترمذي", HADITH, "Jami' at-Tirmidhi"},
        {"He who does not show mercy to others will not be shown mercy.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "مَنْ لَا يَرْحَمُ لَا يُرْحَمُ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Whoever relieves a believer of a distress of this world, Allah will relieve him of a distress of the Day of Resurrection.", "Prophet Muhammad ﷺ — Sahih Muslim", "مَنْ نَفَّسَ عَنْ مُؤْمِنٍ كُرْبَةً مِنْ كُرَبِ الدُّنْيَا، نَفَّسَ اللَّهُ عَنْهُ كُرْبَةً مِنْ كُرَبِ يَوْمِ الْقِيَامَةِ", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim"},
        {"Allah is Gentle and loves gentleness in all things.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "إِنَّ اللَّهَ رَفِيقٌ يُحِبُّ الرِّفْقَ فِي الأَمْرِ كُلِّهِ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"Every act of kindness is charity.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "كُلُّ مَعْرُوفٍ صَدَقَةٌ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim"},
        {"The most perfect believer in faith is the one best in character.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi", "أَكْمَلُ المُؤْمِنِينَ إِيمَانًا أَحْسَنُهُمْ خُلُقًا", "النبي محمد ﷺ — جامع الترمذي", HADITH, "Jami' at-Tirmidhi"},
        {"There are two blessings which many people squander: health and free time.", "Prophet Muhammad ﷺ — Sahih al-Bukhari", "نِعْمَتَانِ مَغْبُونٌ فِيهِمَا كَثِيرٌ مِنَ النَّاسِ: الصِّحَّةُ وَالفَرَاغُ", "النبي محمد ﷺ — صحيح البخاري", HADITH, "Sahih al-Bukhari"},
        // Islamic: scholars & poets
        {"Do not grieve. Anything you lose comes round in another form.", "Rumi", "لا تحزن، فكل ما تفقده يعود إليك في صورة أخرى.", "جلال الدين الرومي", OTHER, ""},
        {"If Allah is with you, whom do you fear? And if Allah is against you, whom can you hope for?", "Ibn al-Qayyim", "إذا كان الله معك فمن تخاف؟ وإذا كان عليك فمن ترجو؟", "ابن القيم", OTHER, ""},
        {"Knowledge is not what is memorized. Knowledge is what benefits.", "Imam al-Shafi'i", "ليس العلم ما حُفِظ، العلم ما نفع.", "الإمام الشافعي", OTHER, ""},
        {"O son of Adam, you are nothing but a number of days; whenever a day passes, a part of you passes.", "Hasan al-Basri", "يا ابن آدم، إنما أنت أيام، كلما ذهب يوم ذهب بعضك.", "الحسن البصري", OTHER, ""},
        {"Judge yourself before you are judged, and weigh your deeds before they are weighed.", "Umar ibn al-Khattab", "حاسبوا أنفسكم قبل أن تُحاسَبوا، وزِنوا أعمالكم قبل أن توزن عليكم.", "عمر بن الخطاب", OTHER, ""},
        {"Patience is of two kinds: patience over what pains you, and patience against what you covet.", "Ali ibn Abi Talib", "الصبر صبران: صبر على ما تكره، وصبر عمّا تحب.", "علي بن أبي طالب", OTHER, ""},
        {"Knowledge is better than wealth: knowledge guards you, while you guard wealth.", "Ali ibn Abi Talib", "العلم خير من المال؛ العلم يحرسك وأنت تحرس المال.", "علي بن أبي طالب", OTHER, ""},
        {"People need knowledge more than they need food and drink, for knowledge is needed with every breath.", "Ahmad ibn Hanbal", "الناس إلى العلم أحوج منهم إلى الطعام والشراب، لأن العلم يُحتاج إليه بعدد الأنفاس.", "أحمد بن حنبل", OTHER, ""},
        {"Desires make slaves out of kings, and patience makes kings out of slaves.", "Al-Ghazali", "الشهوة تجعل الملوك عبيدًا، والصبر يجعل العبيد ملوكًا.", "الإمام الغزالي", OTHER, ""},
        // More motivation, wisdom & life
        {"Not everything that is faced can be changed, but nothing can be changed until it is faced.", "James Baldwin", "ليس كل ما نواجهه يمكن تغييره، لكن لا شيء يتغير ما لم نواجهه.", "جيمس بالدوين", OTHER, ""},
        {"Difficulties strengthen the mind, as labor does the body.", "Seneca", "الصعاب تقوّي العقل كما يقوّي العملُ الجسد.", "سينيكا", OTHER, ""},
        {"The best revenge is to be unlike him who performed the injury.", "Marcus Aurelius", "خير انتقام ألا تكون مثل من أساء إليك.", "ماركوس أوريليوس", OTHER, ""},
        {"No man ever steps in the same river twice, for it's not the same river and he's not the same man.", "Heraclitus", "لا ينزل المرء النهر نفسه مرتين، فلا النهر هو النهر ولا الرجل هو الرجل.", "هيراقليطس", OTHER, ""},
        {"Write it on your heart that every day is the best day in the year.", "Ralph Waldo Emerson", "انقش في قلبك أن كل يوم هو أفضل أيام السنة.", "رالف والدو إيمرسون", OTHER, ""},
        {"Go confidently in the direction of your dreams. Live the life you have imagined.", "Henry David Thoreau", "امضِ بثقة نحو أحلامك، وعِش الحياة التي تخيلتها.", "هنري ديفيد ثورو", OTHER, ""},
        {"I am a slow walker, but I never walk back.", "Abraham Lincoln", "أنا أمشي ببطء، لكنني لا أمشي إلى الوراء أبدًا.", "أبراهام لينكولن", OTHER, ""},
        {"One never notices what has been done; one can only see what remains to be done.", "Marie Curie", "لا يلتفت المرء أبدًا إلى ما أُنجز، ولا يرى إلا ما بقي عليه إنجازه.", "ماري كوري", OTHER, ""},
        {"Try not to become a man of success, but rather try to become a man of value.", "Albert Einstein", "لا تسعَ لأن تكون رجل نجاح، بل اسعَ لأن تكون رجل قيمة.", "ألبرت أينشتاين", OTHER, ""},
        {"Learning never exhausts the mind.", "Leonardo da Vinci", "التعلّم لا يُرهق العقل أبدًا.", "ليوناردو دا فينشي", OTHER, ""},
        {"Great things are done by a series of small things brought together.", "Vincent van Gogh", "الأعمال العظيمة تُنجَز بسلسلة من الأشياء الصغيرة مجتمعةً.", "فينسنت فان جوخ", OTHER, ""},
        {"At the end of the day, we can endure much more than we think we can.", "Frida Kahlo", "في نهاية المطاف، نستطيع أن نحتمل أكثر بكثير مما نظن.", "فريدا كاهلو", OTHER, ""},
        {"Optimism is the faith that leads to achievement.", "Helen Keller", "التفاؤل هو الإيمان الذي يقود إلى الإنجاز.", "هيلين كيلر", OTHER, ""},
        {"Success is to be measured not so much by the position that one has reached in life as by the obstacles which he has overcome.", "Booker T. Washington", "لا يُقاس النجاح بالمكانة التي بلغها المرء في الحياة بقدر ما يُقاس بالعقبات التي تغلّب عليها.", "بوكر ت. واشنطن", OTHER, ""},
        {"Injustice anywhere is a threat to justice everywhere.", "Martin Luther King Jr.", "الظلم في أي مكان تهديد للعدل في كل مكان.", "مارتن لوثر كينغ الابن", OTHER, ""},
        {"Ask not what your country can do for you — ask what you can do for your country.", "John F. Kennedy", "لا تسأل عمّا يمكن لوطنك أن يقدمه لك، بل اسأل عمّا يمكنك أن تقدمه لوطنك.", "جون ف. كينيدي", OTHER, ""},
        {"Everything negative — pressure, challenges — is all an opportunity for me to rise.", "Kobe Bryant", "كل ما هو سلبي، من ضغوط وتحديات، فرصة لي كي أرتقي.", "كوبي براينت", OTHER, ""},
        {"Talent wins games, but teamwork and intelligence win championships.", "Michael Jordan", "الموهبة تكسب المباريات، أما العمل الجماعي والذكاء فيكسبان البطولات.", "مايكل جوردان", OTHER, ""},
        {"Who looks outside, dreams; who looks inside, awakes.", "Carl Jung", "من ينظر إلى الخارج يحلم، ومن ينظر إلى الداخل يستيقظ.", "كارل يونغ", OTHER, ""},
        {"Let everything happen to you: beauty and terror. Just keep going. No feeling is final.", "Rainer Maria Rilke", "دع كل شيء يحدث لك: الجمال والرعب. فقط واصل المسير، فما من شعور يدوم إلى الأبد.", "راينر ماريا ريلكه", OTHER, ""},
        {"Out of suffering have emerged the strongest souls; the most massive characters are seared with scars.", "Khalil Gibran", "من رحم المعاناة خرجت أقوى النفوس، وأعظم الشخصيات موسومة بالندوب.", "جبران خليل جبران", OTHER, ""},
        {"Not all those who wander are lost.", "J.R.R. Tolkien", "ليس كل من يتجول تائهًا.", "ج. ر. ر. تولكين", OTHER, ""},
        {"To live is the rarest thing in the world. Most people exist, that is all.", "Oscar Wilde", "أن تعيش حقًا هو أندر ما في العالم، فمعظم الناس موجودون فحسب.", "أوسكار وايلد", OTHER, ""},
        {"Progress is impossible without change, and those who cannot change their minds cannot change anything.", "George Bernard Shaw", "التقدم مستحيل بلا تغيير، ومن لا يستطيعون تغيير عقولهم لا يستطيعون تغيير أي شيء.", "جورج برنارد شو", OTHER, ""},
        {"The good life is one inspired by love and guided by knowledge.", "Bertrand Russell", "الحياة الطيبة هي التي يُلهمها الحب وتهديها المعرفة.", "برتراند راسل", OTHER, ""},
        {"No need to hurry. No need to sparkle. No need to be anybody but oneself.", "Virginia Woolf", "لا داعي للعجلة. لا داعي للتألق. لا داعي لأن يكون المرء أحدًا سوى نفسه.", "فيرجينيا وولف", OTHER, ""},
        {"Your silence will not protect you.", "Audre Lorde", "صمتك لن يحميك.", "أودري لورد", OTHER, ""},
        {"Desire is a contract you make with yourself to be unhappy until you get what you want.", "Naval Ravikant", "الرغبة عقدٌ تبرمه مع نفسك على أن تبقى تعيسًا حتى تنال ما تريد.", "نافال رافيكانت", OTHER, ""},
        {"Someone's sitting in the shade today because someone planted a tree a long time ago.", "Warren Buffett", "هناك من يجلس في الظل اليوم لأن أحدهم غرس شجرة منذ زمن بعيد.", "وارن بافيت", OTHER, ""},
        {"The first principle is that you must not fool yourself — and you are the easiest person to fool.", "Richard Feynman", "المبدأ الأول هو ألا تخدع نفسك، وأنت أسهل من يمكنك خداعه.", "ريتشارد فاينمان", OTHER, ""},
        {"Somewhere, something incredible is waiting to be known.", "Carl Sagan", "في مكانٍ ما، ثمة شيء مذهل ينتظر أن يُعرف.", "كارل ساغان", OTHER, ""},
        {"Fall seven times, stand up eight.", "Japanese Proverb", "اسقط سبع مرات، وانهض في الثامنة.", "مثل ياباني", OTHER, ""},
        {"Smooth seas do not make skillful sailors.", "African Proverb", "البحار الهادئة لا تصنع بحّارة مهرة.", "مثل أفريقي", OTHER, ""},
        {"A man who moves a mountain begins by carrying away small stones.", "Confucius", "من يريد أن ينقل جبلًا يبدأ بحمل الحجارة الصغيرة.", "كونفوشيوس", OTHER, ""},
        {"Breathing in, I calm body and mind. Breathing out, I smile.", "Thich Nhat Hanh", "مع الشهيق، أُهدّئ جسدي وعقلي. ومع الزفير، أبتسم.", "تيك نات هان", OTHER, ""},
        // ---- v4 balance pass (appended only; indices 0-209 unchanged) ----
        // Love (new category)
        {"Where there is love there is life.", "Mahatma Gandhi", "حيثما يوجد الحب توجد الحياة.", "المهاتما غاندي", OTHER, ""},
        {"Love all, trust a few, do wrong to none.", "William Shakespeare", "أحبِب الجميع، وثِق بالقليل، ولا تظلم أحدًا.", "ويليام شكسبير", OTHER, ""},
        {"Love looks not with the eyes, but with the mind.", "William Shakespeare", "الحب لا يرى بالعينين، بل بالعقل.", "ويليام شكسبير", OTHER, ""},
        {"To love and be loved is to feel the sun from both sides.", "David Viscott", "أن تُحِبّ وتُحَبّ هو أن تشعر بدفء الشمس من الجانبين.", "ديفيد فيسكوت", OTHER, ""},
        {"Love is friendship that has caught fire.", "Ann Landers", "الحب صداقةٌ اشتعلت فيها النار.", "آن لاندرز", OTHER, ""},
        {"We loved with a love that was more than love.", "Edgar Allan Poe", "أحببنا حبًّا كان أكثر من حب.", "إدغار آلان بو", OTHER, ""},
        {"Whatever our souls are made of, his and mine are the same.", "Emily Brontë", "مهما كان ما صُنعت منه أرواحنا، فروحه وروحي من معدن واحد.", "إيميلي برونتي", OTHER, ""},
        {"Love is an irresistible desire to be irresistibly desired.", "Robert Frost", "الحب رغبة لا تُقاوَم في أن تكون مرغوبًا رغبةً لا تُقاوَم.", "روبرت فروست", OTHER, ""},
        {"Love recognizes no barriers.", "Maya Angelou", "الحب لا يعترف بالحواجز.", "مايا أنجيلو", OTHER, ""},
        {"Love is the only force capable of transforming an enemy into a friend.", "Martin Luther King Jr.", "الحب هو القوة الوحيدة القادرة على تحويل العدو إلى صديق.", "مارتن لوثر كينغ الابن", OTHER, ""},
        {"At the touch of love everyone becomes a poet.", "Plato", "بلمسة من الحب يصبح كل إنسان شاعرًا.", "أفلاطون", OTHER, ""},
        {"Love does not dominate; it cultivates.", "Johann Wolfgang von Goethe", "الحب لا يتسلّط، بل يرعى ويُنمّي.", "يوهان فولفغانغ فون غوته", OTHER, ""},
        {"There is only one happiness in this life, to love and be loved.", "George Sand", "ليس في هذه الحياة سوى سعادة واحدة: أن تُحِبّ وتُحَبّ.", "جورج ساند", OTHER, ""},
        // Humor (new category)
        {"I am so clever that sometimes I don't understand a single word of what I am saying.", "Oscar Wilde", "أنا من الذكاء بحيث لا أفهم أحيانًا كلمة واحدة مما أقول.", "أوسكار وايلد", OTHER, ""},
        {"Always forgive your enemies; nothing annoys them so much.", "Oscar Wilde", "سامح أعداءك دائمًا، فلا شيء يغيظهم أكثر من ذلك.", "أوسكار وايلد", OTHER, ""},
        {"I can resist everything except temptation.", "Oscar Wilde", "أستطيع مقاومة كل شيء إلا الإغراء.", "أوسكار وايلد", OTHER, ""},
        {"A day without sunshine is like, you know, night.", "Steve Martin", "يومٌ بلا شمس أشبه، كما تعلم، بالليل.", "ستيف مارتن", OTHER, ""},
        {"I intend to live forever. So far, so good.", "Steven Wright", "أنوي أن أعيش إلى الأبد. وحتى الآن، الأمور على ما يرام.", "ستيفن رايت", OTHER, ""},
        {"The trouble with having an open mind is that people will insist on coming along and trying to put things in it.", "Terry Pratchett", "مشكلة العقل المنفتح أن الناس يصرّون على المجيء ومحاولة وضع أشياء فيه.", "تيري براتشيت", OTHER, ""},
        {"I love deadlines. I love the whooshing noise they make as they go by.", "Douglas Adams", "أنا أحب المواعيد النهائية. أحب صوت الأزيز الذي تصدره وهي تمرّ مسرعة.", "دوغلاس آدامز", OTHER, ""},
        {"The cure for boredom is curiosity. There is no cure for curiosity.", "Dorothy Parker", "علاج الملل هو الفضول. أما الفضول فلا علاج له.", "دوروثي باركر", OTHER, ""},
        {"Get your facts first, then you can distort them as you please.", "Mark Twain", "احصل على الحقائق أولًا، ثم حرّفها كما تشاء.", "مارك توين", OTHER, ""},
        {"If you tell the truth, you don't have to remember anything.", "Mark Twain", "إذا قلت الحقيقة، فلن تحتاج إلى تذكّر أي شيء.", "مارك توين", OTHER, ""},
        {"Everything is funny, as long as it's happening to somebody else.", "Will Rogers", "كل شيء مضحك، ما دام يحدث لشخص آخر.", "ويل روجرز", OTHER, ""},
        {"I refuse to join any club that would have me as a member.", "Groucho Marx", "أرفض الانضمام إلى أي نادٍ يقبل بأمثالي أعضاءً فيه.", "غروتشو ماركس", OTHER, ""},
        {"The secret of staying young is to live honestly, eat slowly, and lie about your age.", "Lucille Ball", "سرّ البقاء شابًّا أن تعيش بصدق، وتأكل على مهل، وتكذب بشأن عمرك.", "لوسيل بول", OTHER, ""},
        // Life
        {"Life can only be understood backwards; but it must be lived forwards.", "Søren Kierkegaard", "لا يمكن فهم الحياة إلا بالنظر إلى الوراء، لكن لا بد أن تُعاش إلى الأمام.", "سورين كيركغور", OTHER, ""},
        {"In three words I can sum up everything I've learned about life: it goes on.", "Robert Frost", "في ثلاث كلمات أستطيع أن ألخّص كل ما تعلمته عن الحياة: إنها تمضي قُدُمًا.", "روبرت فروست", OTHER, ""},
        {"Life is what happens to you while you're busy making other plans.", "John Lennon", "الحياة هي ما يحدث لك بينما أنت منشغل بوضع خطط أخرى.", "جون لينون", OTHER, ""},
        {"May you live all the days of your life.", "Jonathan Swift", "أتمنى أن تحيا كل أيام حياتك.", "جوناثان سويفت", OTHER, ""},
        {"Life is either a daring adventure or nothing at all.", "Helen Keller", "الحياة إما مغامرة جريئة وإما لا شيء على الإطلاق.", "هيلين كيلر", OTHER, ""},
        {"Life isn't about finding yourself. Life is about creating yourself.", "George Bernard Shaw", "ليست الحياة أن تعثر على نفسك، بل أن تصنع نفسك.", "جورج برنارد شو", OTHER, ""},
        {"Do not take life too seriously. You will never get out of it alive.", "Elbert Hubbard", "لا تأخذ الحياة بجدية مفرطة، فلن تخرج منها حيًّا أبدًا.", "إلبرت هوبارد", OTHER, ""},
        {"The longer I live, the more beautiful life becomes.", "Frank Lloyd Wright", "كلما طال بي العمر، ازدادت الحياة جمالًا.", "فرانك لويد رايت", OTHER, ""},
        {"Life shrinks or expands in proportion to one's courage.", "Anaïs Nin", "تنكمش الحياة أو تتسع بقدر شجاعة المرء.", "أناييس نن", OTHER, ""},
        {"Life is a succession of lessons which must be lived to be understood.", "Ralph Waldo Emerson", "الحياة سلسلة من الدروس التي لا بد أن تُعاش كي تُفهم.", "رالف والدو إيمرسون", OTHER, ""},
        {"Life is made of ever so many partings welded together.", "Charles Dickens", "تتكوّن الحياة من فراقاتٍ لا تُحصى التحم بعضها ببعض.", "تشارلز ديكنز", OTHER, ""},
        {"The art of life is to know how to enjoy a little and to endure very much.", "William Hazlitt", "فنّ الحياة أن تعرف كيف تستمتع بالقليل وتتحمّل الكثير.", "ويليام هازلت", OTHER, ""},
        {"Life is the flower for which love is the honey.", "Victor Hugo", "الحياة زهرةٌ رحيقها الحب.", "فيكتور هوغو", OTHER, ""},
        {"Your time is limited, so don't waste it living someone else's life.", "Steve Jobs", "وقتك محدود، فلا تضيّعه في عيش حياة شخص آخر.", "ستيف جوبز", OTHER, ""},
        // Wisdom
        {"Turn your wounds into wisdom.", "Oprah Winfrey", "حوّل جراحك إلى حكمة.", "أوبرا وينفري", OTHER, ""},
        {"It is the mark of an educated mind to be able to entertain a thought without accepting it.", "Aristotle", "من سمات العقل المثقف أن يتأمل فكرةً دون أن يسلّم بها.", "أرسطو", OTHER, ""},
        {"The fool doth think he is wise, but the wise man knows himself to be a fool.", "William Shakespeare", "الأحمق يظن أنه حكيم، أما الحكيم فيعرف أنه أحمق.", "ويليام شكسبير", OTHER, ""},
        {"Silence is a source of great strength.", "Lao Tzu", "الصمت منبعٌ لقوة عظيمة.", "لاو تزه", OTHER, ""},
        {"Knowledge is the antidote to fear.", "Ralph Waldo Emerson", "المعرفة ترياق الخوف.", "رالف والدو إيمرسون", OTHER, ""},
        // Motivation
        {"Don't watch the clock; do what it does. Keep going.", "Sam Levenson", "لا تراقب الساعة، بل افعل ما تفعله: واصل المسير.", "سام ليفنسون", OTHER, ""},
        {"The harder I work, the luckier I get.", "Samuel Goldwyn", "كلما ازددتُ اجتهادًا في العمل، ازداد حظي.", "صامويل غولدوين", OTHER, ""},
        {"Believe you can and you're halfway there.", "Theodore Roosevelt", "آمِن بأنك تستطيع، تكن قد قطعت نصف الطريق.", "ثيودور روزفلت", OTHER, ""},
        {"What you get by achieving your goals is not as important as what you become by achieving your goals.", "Zig Ziglar", "ما تناله بتحقيق أهدافك ليس بأهمية ما تصير إليه بتحقيقها.", "زيغ زيغلار", OTHER, ""},
        {"Action is the foundational key to all success.", "Pablo Picasso", "العمل هو المفتاح الأساسي لكل نجاح.", "بابلو بيكاسو", OTHER, ""},
        // 260-279 Qur'an
        {"My Lord, increase me in knowledge.", "Qur'an 20:114", "رَّبِّ زِدْنِى عِلْمًا", "القرآن الكريم، طه ١١٤", QURAN, "20:114"},
        {"My Lord, forgive and have mercy; You are the best of the merciful.", "Qur'an 23:118", "رَّبِّ ٱغْفِرْ وَٱرْحَمْ وَأَنتَ خَيْرُ ٱلرَّٰحِمِينَ", "القرآن الكريم، المؤمنون ١١٨", QURAN, "23:118"},
        {"My Lord, grant me a child from among the righteous.", "Qur'an 37:100", "رَبِّ هَبْ لِى مِنَ ٱلصَّـٰلِحِينَ", "القرآن الكريم، الصافات ١٠٠", QURAN, "37:100"},
        {"Our Lord, accept this from us. You are the All-Hearing, the All-Knowing.", "Qur'an 2:127", "رَبَّنَا تَقَبَّلْ مِنَّآ ۖ إِنَّكَ أَنتَ ٱلسَّمِيعُ ٱلْعَلِيمُ", "القرآن الكريم، البقرة ١٢٧", QURAN, "2:127"},
        {"We hear and we obey. Grant us Your forgiveness, our Lord; to You is the return.", "Qur'an 2:285", "سَمِعْنَا وَأَطَعْنَا ۖ غُفْرَانَكَ رَبَّنَا وَإِلَيْكَ ٱلْمَصِيرُ", "القرآن الكريم، البقرة ٢٨٥", QURAN, "2:285"},
        {"Our Lord, do not take us to task if we forget or make a mistake.", "Qur'an 2:286", "رَبَّنَا لَا تُؤَاخِذْنَآ إِن نَّسِينَآ أَوْ أَخْطَأْنَا", "القرآن الكريم، البقرة ٢٨٦", QURAN, "2:286"},
        {"Our Lord, do not let our hearts stray after You have guided us, and grant us mercy from Yourself. You are the Bestower.", "Qur'an 3:8", "رَبَّنَا لَا تُزِغْ قُلُوبَنَا بَعْدَ إِذْ هَدَيْتَنَا وَهَبْ لَنَا مِن لَّدُنكَ رَحْمَةً ۚ إِنَّكَ أَنتَ ٱلْوَهَّابُ", "القرآن الكريم، آل عمران ٨", QURAN, "3:8"},
        {"Our Lord, we have believed, so forgive us our sins and protect us from the punishment of the Fire.", "Qur'an 3:16", "رَبَّنَآ إِنَّنَآ ءَامَنَّا فَٱغْفِرْ لَنَا ذُنُوبَنَا وَقِنَا عَذَابَ ٱلنَّارِ", "القرآن الكريم، آل عمران ١٦", QURAN, "3:16"},
        {"Our Lord, You did not create this without purpose. Glory be to You; protect us from the punishment of the Fire.", "Qur'an 3:191", "رَبَّنَا مَا خَلَقْتَ هَـٰذَا بَـٰطِلًا سُبْحَـٰنَكَ فَقِنَا عَذَابَ ٱلنَّارِ", "القرآن الكريم، آل عمران ١٩١", QURAN, "3:191"},
        {"Our Lord, forgive us our sins, remove our misdeeds, and let us die among the righteous.", "Qur'an 3:193", "رَبَّنَا فَٱغْفِرْ لَنَا ذُنُوبَنَا وَكَفِّرْ عَنَّا سَيِّـَٔاتِنَا وَتَوَفَّنَا مَعَ ٱلْأَبْرَارِ", "القرآن الكريم، آل عمران ١٩٣", QURAN, "3:193"},
        {"Our Lord, we believe, so record us among the witnesses.", "Qur'an 5:83", "رَبَّنَآ ءَامَنَّا فَٱكْتُبْنَا مَعَ ٱلشَّـٰهِدِينَ", "القرآن الكريم، المائدة ٨٣", QURAN, "5:83"},
        {"Our Lord, we have wronged ourselves. If You do not forgive us and have mercy on us, we will surely be among the losers.", "Qur'an 7:23", "رَبَّنَا ظَلَمْنَآ أَنفُسَنَا وَإِن لَّمْ تَغْفِرْ لَنَا وَتَرْحَمْنَا لَنَكُونَنَّ مِنَ ٱلْخَـٰسِرِينَ", "القرآن الكريم، الأعراف ٢٣", QURAN, "7:23"},
        {"My Lord, make me one who keeps up prayer, and from my descendants too. Our Lord, accept my prayer.", "Qur'an 14:40", "رَبِّ ٱجْعَلْنِى مُقِيمَ ٱلصَّلَوٰةِ وَمِن ذُرِّيَّتِى ۚ رَبَّنَا وَتَقَبَّلْ دُعَآءِ", "القرآن الكريم، إبراهيم ٤٠", QURAN, "14:40"},
        {"Our Lord, forgive me, my parents and the believers on the Day the reckoning takes place.", "Qur'an 14:41", "رَبَّنَا ٱغْفِرْ لِى وَلِوَٰلِدَىَّ وَلِلْمُؤْمِنِينَ يَوْمَ يَقُومُ ٱلْحِسَابُ", "القرآن الكريم، إبراهيم ٤١", QURAN, "14:41"},
        {"Our Lord, grant us mercy from Yourself, and guide us rightly in our affair.", "Qur'an 18:10", "رَبَّنَآ ءَاتِنَا مِن لَّدُنكَ رَحْمَةً وَهَيِّئْ لَنَا مِنْ أَمْرِنَا رَشَدًا", "القرآن الكريم، الكهف ١٠", QURAN, "18:10"},
        {"Our Lord, grant us joy in our spouses and children, and make us an example for the righteous.", "Qur'an 25:74", "رَبَّنَا هَبْ لَنَا مِنْ أَزْوَٰجِنَا وَذُرِّيَّـٰتِنَا قُرَّةَ أَعْيُنٍ وَٱجْعَلْنَا لِلْمُتَّقِينَ إِمَامًا", "القرآن الكريم، الفرقان ٧٤", QURAN, "25:74"},
        {"Our Lord, You encompass all things in mercy and knowledge.", "Qur'an 40:7", "رَبَّنَا وَسِعْتَ كُلَّ شَىْءٍ رَّحْمَةً وَعِلْمًا", "القرآن الكريم، غافر ٧", QURAN, "40:7"},
        {"Our Lord, forgive us and our brothers who preceded us in faith, and put no resentment in our hearts toward believers. Our Lord, You are Kind, Most Merciful.", "Qur'an 59:10", "رَبَّنَا ٱغْفِرْ لَنَا وَلِإِخْوَٰنِنَا ٱلَّذِينَ سَبَقُونَا بِٱلْإِيمَـٰنِ وَلَا تَجْعَلْ فِى قُلُوبِنَا غِلًّا لِّلَّذِينَ ءَامَنُواْ رَبَّنَآ إِنَّكَ رَءُوفٌ رَّحِيمٌ", "القرآن الكريم، الحشر ١٠", QURAN, "59:10"},
        {"Our Lord, in You we trust, to You we turn, and to You is the return.", "Qur'an 60:4", "رَّبَّنَا عَلَيْكَ تَوَكَّلْنَا وَإِلَيْكَ أَنَبْنَا وَإِلَيْكَ ٱلْمَصِيرُ", "القرآن الكريم، الممتحنة ٤", QURAN, "60:4"},
        {"Our Lord, perfect our light for us and forgive us. You have power over all things.", "Qur'an 66:8", "رَبَّنَآ أَتْمِمْ لَنَا نُورَنَا وَٱغْفِرْ لَنَآ ۖ إِنَّكَ عَلَىٰ كُلِّ شَىْءٍ قَدِيرٌ", "القرآن الكريم، التحريم ٨", QURAN, "66:8"},
        // 280-299 hadith (Nawawi 40 numbering)
        {"Religion is sincere goodwill.", "Prophet Muhammad ﷺ — Sahih Muslim · Nawawi 7", "الدِّينُ النَّصِيحَةُ", "النبي محمد ﷺ — صحيح مسلم · الأربعون النووية ٧", HADITH, "Sahih Muslim; Nawawi 40: 7"},
        {"Leave what makes you doubt for what does not make you doubt.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi (Hasan Sahih) · Nawawi 11", "دَعْ مَا يُرِيبُك إلَى مَا لَا يُرِيبُك", "النبي محمد ﷺ — جامع الترمذي (حسن صحيح) · الأربعون النووية ١١", HADITH, "Jami' at-Tirmidhi; Nawawi 40: 11"},
        {"Part of the excellence of a person's Islam is leaving what does not concern him.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi (Hasan) · Nawawi 12", "مِنْ حُسْنِ إسْلَامِ الْمَرْءِ تَرْكُهُ مَا لَا يَعْنِيهِ", "النبي محمد ﷺ — جامع الترمذي (حسن) · الأربعون النووية ١٢", HADITH, "Jami' at-Tirmidhi; Nawawi 40: 12"},
        {"Whoever believes in Allah and the Last Day, let him be generous to his neighbour.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "مَنْ كَانَ يُؤْمِنُ بِاَللَّهِ وَالْيَوْمِ الْآخِرِ فَلْيُكْرِمْ جَارَهُ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim; Nawawi 40: 15"},
        {"Do not become angry.", "Prophet Muhammad ﷺ — Sahih al-Bukhari · Nawawi 16", "لَا تَغْضَبْ", "النبي محمد ﷺ — صحيح البخاري · الأربعون النووية ١٦", HADITH, "Sahih al-Bukhari; Nawawi 40: 16"},
        {"Be mindful of Allah wherever you are, follow a bad deed with a good one that erases it, and treat people with good character.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi", "اتَّقِ اللَّهَ حَيْثُمَا كُنْت، وَأَتْبِعْ السَّيِّئَةَ الْحَسَنَةَ تَمْحُهَا، وَخَالِقْ النَّاسَ بِخُلُقٍ حَسَنٍ", "النبي محمد ﷺ — جامع الترمذي", HADITH, "Jami' at-Tirmidhi; Nawawi 40: 18"},
        {"Be mindful of Allah and He will protect you; be mindful of Allah and you will find Him before you.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi", "احْفَظْ اللَّهَ يَحْفَظْك، احْفَظْ اللَّهَ تَجِدْهُ تُجَاهَك", "النبي محمد ﷺ — جامع الترمذي", HADITH, "Jami' at-Tirmidhi; Nawawi 40: 19"},
        {"Say: I believe in Allah, then stay steadfast.", "Prophet Muhammad ﷺ — Sahih Muslim · Nawawi 21", "قُلْ: آمَنْت بِاَللَّهِ ثُمَّ اسْتَقِمْ", "النبي محمد ﷺ — صحيح مسلم · الأربعون النووية ٢١", HADITH, "Sahih Muslim; Nawawi 40: 21"},
        {"Prayer is light, charity is proof, and patience is illumination.", "Prophet Muhammad ﷺ — Sahih Muslim", "الصَّلَاةُ نُورٌ، وَالصَّدَقَةُ بُرْهَانٌ، وَالصَّبْرُ ضِيَاءٌ", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim; Nawawi 40: 23"},
        {"A good word is charity.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "الْكَلِمَةُ الطَّيِّبَةُ صَدَقَةٌ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim; Nawawi 40: 26"},
        {"Removing something harmful from the road is charity.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "تُمِيطُ الْأَذَى عَنْ الطَّرِيقِ صَدَقَةٌ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim; Nawawi 40: 26"},
        {"Righteousness is good character.", "Prophet Muhammad ﷺ — Sahih Muslim · Nawawi 27", "الْبِرُّ حُسْنُ الْخُلُقِ", "النبي محمد ﷺ — صحيح مسلم · الأربعون النووية ٢٧", HADITH, "Sahih Muslim; Nawawi 40: 27"},
        {"Charity extinguishes sin as water extinguishes fire.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi", "الصَّدَقَةُ تُطْفِئُ الْخَطِيئَةَ كَمَا يُطْفِئُ الْمَاءُ النَّارَ", "النبي محمد ﷺ — جامع الترمذي", HADITH, "Jami' at-Tirmidhi; Nawawi 40: 29"},
        {"Whoever eases things for someone in difficulty, Allah will ease things for him in this world and the Hereafter.", "Prophet Muhammad ﷺ — Sahih Muslim", "مَنْ يَسَّرَ عَلَى مُعْسِرٍ، يَسَّرَ اللَّهُ عَلَيْهِ فِي الدُّنْيَا وَالْآخِرَةِ", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim; Nawawi 40: 36"},
        {"Whoever takes a path seeking knowledge, Allah makes easy for him a path to Paradise.", "Prophet Muhammad ﷺ — Sahih Muslim", "مَنْ سَلَكَ طَرِيقًا يَلْتَمِسُ فِيهِ عِلْمًا سَهَّلَ اللَّهُ لَهُ بِهِ طَرِيقًا إلَى الْجَنَّةِ", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim; Nawawi 40: 36"},
        {"Allah helps His servant as long as the servant helps his brother.", "Prophet Muhammad ﷺ — Sahih Muslim", "اللَّهُ فِي عَوْنِ الْعَبْدِ مَا كَانَ الْعَبْدُ فِي عَوْنِ أَخِيهِ", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim; Nawawi 40: 36"},
        {"Whoever covers a Muslim's faults, Allah will cover his in this world and the Hereafter.", "Prophet Muhammad ﷺ — Sahih Muslim", "مَنْ سَتَرَ مُسْلِما سَتَرَهُ اللهُ فِي الدُّنْيَا وَالْآخِرَةِ", "النبي محمد ﷺ — صحيح مسلم", HADITH, "Sahih Muslim; Nawawi 40: 36"},
        {"Allah has prescribed excellence in all things.", "Prophet Muhammad ﷺ — Sahih Muslim · Nawawi 17", "إنَّ اللَّهَ كَتَبَ الْإِحْسَانَ عَلَى كُلِّ شَيْءٍ", "النبي محمد ﷺ — صحيح مسلم · الأربعون النووية ١٧", HADITH, "Sahih Muslim; Nawawi 40: 17"},
        {"In the body is a piece of flesh: if it is sound, the whole body is sound; if it is corrupt, the whole body is corrupt. It is the heart.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "أَلَا وَإِنَّ فِي الْجَسَدِ مُضْغَةً إذَا صَلَحَتْ صَلَحَ الْجَسَدُ كُلُّهُ، وَإذَا فَسَدَتْ فَسَدَ الْجَسَدُ كُلُّهُ، أَلَا وَهِيَ الْقَلْبُ", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim; Nawawi 40: 6"},
        {"Whoever intends a good deed but does not do it, Allah records it with Himself as a complete good deed.", "Prophet Muhammad ﷺ — Sahih al-Bukhari & Muslim", "فَمَنْ هَمَّ بِحَسَنَةٍ فَلَمْ يَعْمَلْهَا كَتَبَهَا اللَّهُ عِنْدَهُ حَسَنَةً كَامِلَةً", "النبي محمد ﷺ — صحيح البخاري ومسلم", HADITH, "Sahih al-Bukhari & Muslim; Nawawi 40: 37"},
        // 300-319 wisdom / life / motivation / love / humor
        {"The best speech is brief and to the point.", "Arabic proverb", "خير الكلام ما قلّ ودلّ.", "مثل عربي", OTHER, ""},
        {"In patience there is safety; in haste, regret.", "Arabic proverb", "في التأني السلامة، وفي العجلة الندامة.", "مثل عربي", OTHER, ""},
        {"Measure twice, cut once.", "Proverb", "قِس مرتين واقطع مرة.", "مثل", OTHER, ""},
        {"The truth is rarely pure and never simple.", "Oscar Wilde", "الحقيقة نادرًا ما تكون خالصة، وليست بسيطة أبدًا.", "أوسكار وايلد", OTHER, ""},
        {"Turn your face to the sun, and the shadows fall behind you.", "Māori proverb", "وجّه وجهك نحو الشمس تقع الظلال خلفك.", "مثل ماوري", OTHER, ""},
        {"A joy shared is a joy doubled.", "German proverb", "الفرحة المشتركة فرحتان.", "مثل ألماني", OTHER, ""},
        {"The most wasted of days is one without laughter.", "Nicolas Chamfort", "أضيع الأيام يوم لا ضحك فيه.", "نيكولا شامفور", OTHER, ""},
        {"Health is a crown on the heads of the healthy, seen only by the sick.", "Arabic saying", "الصحة تاج على رؤوس الأصحاء لا يراه إلا المرضى.", "قول مأثور", OTHER, ""},
        {"Whoever strives, finds.", "Arabic proverb", "من جدّ وجد.", "مثل عربي", OTHER, ""},
        {"Little by little, the bird builds its nest.", "French proverb", "شيئًا فشيئًا يبني الطائر عشه.", "مثل فرنسي", OTHER, ""},
        {"Well begun is half done.", "Proverb", "البداية الحسنة نصف العمل.", "مثل", OTHER, ""},
        {"After the rain comes the sunshine.", "Proverb", "بعد المطر تشرق الشمس.", "مثل", OTHER, ""},
        {"There is no charm equal to tenderness of heart.", "Jane Austen", "لا سحر يضاهي رقة القلب.", "جين أوستن", OTHER, ""},
        {"Work is love made visible.", "Khalil Gibran", "العمل هو الحب وقد صار مرئيًا.", "جبران خليل جبران", OTHER, ""},
        {"Choose the neighbour before the house.", "Arabic proverb", "الجار قبل الدار.", "مثل عربي", OTHER, ""},
        {"Love and a cough cannot be hidden.", "Latin proverb", "الحب والسعال لا يخفيان.", "مثل لاتيني", OTHER, ""},
        {"In his mother's eyes, even a monkey is a gazelle.", "Arabic proverb", "القرد في عين أمه غزال.", "مثل عربي", OTHER, ""},
        {"I like work: it fascinates me. I can sit and look at it for hours.", "Jerome K. Jerome", "أنا أحب العمل، إنه يسحرني، أستطيع أن أجلس وأتأمله ساعات.", "جيروم ك. جيروم", OTHER, ""},
        {"Man is the only animal that blushes. Or needs to.", "Mark Twain", "الإنسان هو الحيوان الوحيد الذي يحمرّ خجلًا، أو يحتاج إلى ذلك.", "مارك توين", OTHER, ""},
        {"Laugh and the world laughs with you; snore and you sleep alone.", "Anthony Burgess", "اضحك يضحك العالم معك، واشخر تنم وحدك.", "أنتوني برجس", OTHER, ""},
        // ---- 0.9.6: verified Qur'an (Clear Quran English) and hadith ----
        {"So, surely with hardship comes ease.", "Qur'an 94:5", "فَإِنَّ مَعَ ٱلْعُسْرِ يُسْرًا", "القرآن الكريم", QURAN, "94:5"},
        {"Turning to your Lord alone with hope.", "Qur'an 94:8", "وَإِلَىٰ رَبِّكَ فَٱرْغَب", "القرآن الكريم", QURAN, "94:8"},
        {"And provide for them from sources they could never imagine.", "Qur'an 65:3", "وَيَرْزُقْهُ مِنْ حَيْثُ لَا يَحْتَسِبُ", "القرآن الكريم", QURAN, "65:3"},
        {"Certainly Allah achieves His Will. Allah has already set a destiny for everything.", "Qur'an 65:3", "إِنَّ ٱللَّهَ بَـٰلِغُ أَمْرِهِۦ ۚ قَدْ جَعَلَ ٱللَّهُ لِكُلِّ شَىْءٍ قَدْرًا", "القرآن الكريم", QURAN, "65:3"},
        {"Allah does not require of any soul beyond what He has given it.", "Qur'an 65:7", "لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا مَآ ءَاتَىٰهَا", "القرآن الكريم", QURAN, "65:7"},
        {"There is no moving creature on earth whose provision is not guaranteed by Allah.", "Qur'an 11:6", "وَمَا مِن دَآبَّةٍۢ فِى ٱلْأَرْضِ إِلَّا عَلَى ٱللَّهِ رِزْقُهَا", "القرآن الكريم", QURAN, "11:6"},
        {"How wonderful is the case of a believer; there is good for him in everything and this applies only to a believer. If prosperity attends him, he expresses gratitude to Allah and that is good for him; and if adversity befalls him, he endures it patiently and that is better for him.", "Prophet Muhammad ﷺ — Sahih Muslim · Riyad as-Salihin 27", "عجبا لأمر المؤمن إن أمره كله له خير، وليس ذلك لأحد إلا للمؤمن: إن أصابته سراء شكر فكان خيراً له، وإن أصابته ضراء صبر فكان خيراً له", "النبي محمد ﷺ — صحيح مسلم · رياض الصالحين ٢٧", HADITH, "Sahih Muslim · Riyad as-Salihin 27"},
        {"Never a believer is stricken with a discomfort, an illness, an anxiety, a grief or mental worry or even the pricking of a thorn but Allah will expiate his sins on account of his patience.", "Prophet Muhammad ﷺ — al-Bukhari & Muslim · Riyad as-Salihin 37", "ما يصيب المسلم من نصب ولا وصب ولا هم ولا حزن ولا أذى ولا غم، حتى الشوكة يشاكها إلا كفر الله بها من خطاياه", "النبي محمد ﷺ — البخاري ومسلم · رياض الصالحين ٣٧", HADITH, "al-Bukhari & Muslim · Riyad as-Salihin 37"},
        {"If you were to rely upon Allah with the required reliance, then He would provide for you just as a bird is provided for, it goes out in the morning empty, and returns full.", "Prophet Muhammad ﷺ — Jami' at-Tirmidhi 2344 (Hasan)", "لَوْ أَنَّكُمْ كُنْتُمْ تَوَكَّلُونَ عَلَى اللَّهِ حَقَّ تَوَكُّلِهِ لَرُزِقْتُمْ كَمَا تُرْزَقُ الطَّيْرُ تَغْدُو خِمَاصًا وَتَرُوحُ بِطَانًا", "النبي محمد ﷺ — جامع الترمذي ٢٣٤٤ (حسن)", HADITH, "Jami' at-Tirmidhi 2344 (Hasan)"},
        {"When a Muslim spends something on his family intending to receive Allah's reward it is regarded as Sadaqa for him.", "Prophet Muhammad ﷺ — Sahih al-Bukhari 5351", "إِذَا أَنْفَقَ الْمُسْلِمُ نَفَقَةً عَلَى أَهْلِهِ وَهْوَ يَحْتَسِبُهَا، كَانَتْ لَهُ صَدَقَةً", "النبي محمد ﷺ — صحيح البخاري ٥٣٥١", HADITH, "Sahih al-Bukhari 5351"},
        {"Allah said, 'O son of Adam! Spend, and I shall spend on you.'", "Prophet Muhammad ﷺ — Sahih al-Bukhari 5352", "قَالَ اللَّهُ أَنْفِقْ يَا ابْنَ آدَمَ أُنْفِقْ عَلَيْكَ", "النبي محمد ﷺ — صحيح البخاري ٥٣٥٢", HADITH, "Sahih al-Bukhari 5352"},
        {"There are two statements that are light for the tongue to remember, heavy in the Scales and are dear to the Merciful: Subhan-Allahi wa bihamdihi, Subhan-Allahil-Azim.", "Prophet Muhammad ﷺ — al-Bukhari & Muslim · Riyad as-Salihin 1408", "كلمتان خفيفتان على اللسان، ثقيلتان في الميزان، حبيبتان إلى الرحمن: سبحان الله وبحمده، سبحان الله العظيم", "النبي محمد ﷺ — البخاري ومسلم · رياض الصالحين ١٤٠٨", HADITH, "al-Bukhari & Muslim · Riyad as-Salihin 1408"},
        {"O Allah! I beseech You for guidance, piety, chastity and contentment.", "Prophet Muhammad ﷺ — Sahih Muslim · Riyad as-Salihin 1468", "اللهم إني أسألك الهدى، والتقى، والعفاف، والغنى", "النبي محمد ﷺ — صحيح مسلم · رياض الصالحين ١٤٦٨", HADITH, "Sahih Muslim · Riyad as-Salihin 1468"},
        {"The Prophet David used not to eat except from the earnings of his manual labor.", "Prophet Muhammad ﷺ — Sahih al-Bukhari 2073", "أَنَّ دَاوُدَ ـ عَلَيْهِ السَّلاَمُ ـ كَانَ لاَ يَأْكُلُ إِلاَّ مِنْ عَمَلِ يَدِهِ", "النبي محمد ﷺ — صحيح البخاري ٢٠٧٣", HADITH, "Sahih al-Bukhari 2073"},
        {"Kindness is not to be found in anything but that it adds to its beauty and it is not withdrawn from anything but it makes it defective.", "Prophet Muhammad ﷺ — Sahih Muslim 2594a", "إن الرفق لا يكون في شئ إلا زانه، ولا ينزع من شئ إلا شانه", "النبي محمد ﷺ — صحيح مسلم ٢٥٩٤", HADITH, "Sahih Muslim 2594a"},
        {"Nobody can be given a blessing better and more encompassing than patience.", "Prophet Muhammad ﷺ — al-Bukhari & Muslim · Riyad as-Salihin 26", "وما أعطي أحد عطاءً خيراً وأوسع من الصبر", "النبي محمد ﷺ — البخاري ومسلم · رياض الصالحين ٢٦", HADITH, "al-Bukhari & Muslim · Riyad as-Salihin 26"},
    };

    /** Parallel to ALL: one category per quote index. */
    private static final String[] CATS = {
        // 0-11
        "Motivation", "Wisdom", "Motivation", "Motivation", "Motivation", "Motivation",
        "Wisdom", "Wisdom", "Wisdom", "Wisdom", "Motivation", "Life",
        // 12-23
        "Motivation", "Wisdom", "Wisdom", "Wisdom", "Wisdom", "Wisdom",
        "Motivation", "Wisdom", "Wisdom", "Motivation", "Motivation", "Wisdom",
        // 24-35
        "Motivation", "Wisdom", "Wisdom", "Wisdom", "Life", "Motivation",
        "Motivation", "Motivation", "Life", "Life", "Life", "Life",
        // 36-47
        "Motivation", "Wisdom", "Life", "Life", "Motivation", "Life",
        "Wisdom", "Motivation", "Motivation", "Motivation", "Wisdom", "Motivation",
        // 48-59
        "Motivation", "Motivation", "Life", "Life", "Life", "Wisdom",
        "Wisdom", "Wisdom", "Motivation", "Wisdom", "Wisdom", "Wisdom",
        // 60-71
        "Motivation", "Wisdom", "Motivation", "Motivation", "Motivation", "Motivation",
        "Motivation", "Wisdom", "Motivation", "Motivation", "Wisdom", "Wisdom",
        // 72-91 Qur'an, 92-100 hadith, 101-109 scholars
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic",
        // 110-134 appended motivation / wisdom / life
        "Motivation", "Motivation", "Wisdom", "Life", "Wisdom", "Wisdom",
        "Wisdom", "Wisdom", "Motivation", "Motivation", "Wisdom", "Wisdom",
        "Motivation", "Motivation", "Life", "Life", "Life", "Life",
        "Motivation", "Motivation", "Motivation", "Motivation", "Motivation",
        "Life", "Life",
        // 135-174 v3 Islamic expansion (18 Qur'an, 13 hadith, 9 scholars)
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic",
        // 175-209 v3 motivation / wisdom / life
        "Wisdom", "Motivation", "Wisdom", "Wisdom", "Life", "Motivation",
        "Motivation", "Wisdom", "Wisdom", "Wisdom", "Motivation", "Life",
        "Motivation", "Motivation", "Life", "Life", "Motivation", "Motivation",
        "Wisdom", "Life", "Life", "Life", "Life", "Wisdom",
        "Life", "Life", "Motivation", "Wisdom", "Wisdom", "Wisdom",
        "Wisdom", "Motivation", "Motivation", "Motivation", "Life",
        // 210-259 v4 balance pass (13 Love, 13 Humor, 14 Life, 5 Wisdom,
        // 5 Motivation; Islamic stays 78)
        "Love", "Love", "Love", "Love", "Love", "Love",
        "Love", "Love", "Love", "Love", "Love", "Love", "Love",
        "Humor", "Humor", "Humor", "Humor", "Humor", "Humor",
        "Humor", "Humor", "Humor", "Humor", "Humor", "Humor", "Humor",
        "Life", "Life", "Life", "Life", "Life", "Life",
        "Life", "Life", "Life", "Life", "Life", "Life", "Life", "Life",
        "Wisdom", "Wisdom", "Wisdom", "Wisdom", "Wisdom",
        "Motivation", "Motivation", "Motivation", "Motivation", "Motivation",
        // 260-299 v5 Qur'an and hadith
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        // 300-319 v5
        "Wisdom", "Wisdom", "Wisdom", "Wisdom",
        "Life", "Life", "Life", "Life",
        "Motivation", "Motivation", "Motivation", "Motivation",
        "Love", "Love", "Love", "Love",
        "Humor", "Humor", "Humor", "Humor",
        // 320-335 0.9.6
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic", "Islamic", "Islamic", "Islamic", "Islamic",
        "Islamic",
    };

    public static int count() { return ALL.length; }

    /** Category for a quote index; never crashes on a mismatch. */
    public static String category(int i) {
        int idx = Math.floorMod(i, ALL.length);
        if (idx < CATS.length && CATS[idx] != null) return CATS[idx];
        return "Life";
    }

    /** Indexes in a category ("All" or null = everything), in order. */
    public static java.util.List<Integer> indicesFor(String category) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        boolean all = category == null || "All".equals(category);
        for (int i = 0; i < ALL.length; i++) {
            if (all || category(i).equals(category)) out.add(i);
        }
        return out;
    }

    /**
     * Quote-of-the-day pool size, frozen at the v3 library size. Growing
     * ALL must not reshuffle which quote a given date maps to (today's
     * quote changing under the user after an update reads as a bug), so
     * ofTheDay mods by this, not ALL.length. New quotes are reachable via
     * browsing, shuffle and their categories.
     */
    public static final int QOTD_POOL = 210;

    /** Deterministic quote-of-the-day index from a yyyy-MM-dd key. */
    public static int ofTheDay(String dateKey) {
        int h = 0;
        for (int i = 0; i < dateKey.length(); i++) h = h * 31 + dateKey.charAt(i);
        return Math.floorMod(h, Math.min(QOTD_POOL, ALL.length));
    }

    private static String[] entry(int i) {
        return ALL[Math.floorMod(i, ALL.length)];
    }

    private static String pick(String[] q, int arField, int enField) {
        return q[arField] != null ? q[arField] : q[enField];
    }

    /** Surah number, English name, Arabic name (surahs used in ALL). */
    private static final String[][] SURAHS = {
        {"2", "Al-Baqarah", "البقرة"},
        {"3", "Ali 'Imran", "آل عمران"},
        {"5", "Al-Ma'idah", "المائدة"},
        {"7", "Al-A'raf", "الأعراف"},
        {"8", "Al-Anfal", "الأنفال"},
        {"9", "At-Tawbah", "التوبة"},
        {"11", "Hud", "هود"},
        {"12", "Yusuf", "يوسف"},
        {"13", "Ar-Ra'd", "الرعد"},
        {"14", "Ibrahim", "إبراهيم"},
        {"16", "An-Nahl", "النحل"},
        {"18", "Al-Kahf", "الكهف"},
        {"20", "Ta-Ha", "طه"},
        {"21", "Al-Anbya", "الأنبياء"},
        {"23", "Al-Mu'minun", "المؤمنون"},
        {"25", "Al-Furqan", "الفرقان"},
        {"28", "Al-Qasas", "القصص"},
        {"29", "Al-'Ankabut", "العنكبوت"},
        {"37", "As-Saffat", "الصافات"},
        {"39", "Az-Zumar", "الزمر"},
        {"40", "Ghafir", "غافر"},
        {"49", "Al-Hujurat", "الحجرات"},
        {"53", "An-Najm", "النجم"},
        {"55", "Ar-Rahman", "الرحمن"},
        {"57", "Al-Hadid", "الحديد"},
        {"59", "Al-Hashr", "الحشر"},
        {"60", "Al-Mumtahanah", "الممتحنة"},
        {"64", "At-Taghabun", "التغابن"},
        {"65", "At-Talaq", "الطلاق"},
        {"66", "At-Tahrim", "التحريم"},
        {"93", "Ad-Duhaa", "الضحى"},
        {"94", "Ash-Sharh", "الشرح"},
    };

    private static String arabicDigits(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c >= '0' && c <= '9' ? (char) ('\u0660' + c - '0') : c);
        }
        return b.toString();
    }

    /** "Surah Ash-Sharh (الشرح) 94:5"; Arabic mode "سورة الشرح ٩٤:٥". */
    private static String surahRef(String ref, boolean ar) {
        String num = ref.substring(0, ref.indexOf(':'));
        for (String[] s : SURAHS) {
            if (!s[0].equals(num)) continue;
            if (ar) return "سورة " + s[2] + " " + arabicDigits(ref);
            // LRM keeps the reference after the Arabic name.
            return "Surah " + s[1] + " \u200E(" + s[2] + ")\u200E " + ref;
        }
        return ref;
    }

    /** Arabic verse with its ayah number(s); ranges are split on U+06DD. */
    private static String numbered(String text, String ref) {
        int ayah = Integer.parseInt(
                ref.substring(ref.indexOf(':') + 1).split("-")[0]);
        StringBuilder b = new StringBuilder();
        for (String part : text.split(" \u06DD ")) {
            if (b.length() > 0) b.append(' ');
            b.append(part).append(' ')
                    .append(arabicDigits(String.valueOf(ayah++)));
        }
        return b.toString();
    }

    /** Main line. Arabic mode: Arabic. English mode: Arabic for Qur'an/hadith. */
    public static String primary(int i, boolean ar) {
        String[] q = entry(i);
        if (QURAN.equals(q[TYPE])) return numbered(q[AR], q[REF]);
        return ar || !OTHER.equals(q[TYPE]) ? pick(q, AR, EN) : q[EN];
    }

    /** English under Qur'an/hadith Arabic in English mode, otherwise "". */
    public static String secondary(int i, boolean ar) {
        String[] q = entry(i);
        return !ar && !OTHER.equals(q[TYPE]) && q[AR] != null ? q[EN] : "";
    }

    public static String author(int i, boolean ar) {
        String[] q = entry(i);
        if (QURAN.equals(q[TYPE])) return surahRef(q[REF], ar);
        return ar ? pick(q, AUTHOR_AR, AUTHOR_EN) : q[AUTHOR_EN];
    }

    /** Display label for a category key or chip; keys stay English. */
    public static String categoryLabel(String key, boolean ar) {
        if (!ar) return key;
        switch (key) {
            case "All": return "الكل";
            case "Islamic": return "إسلاميات";
            case "Motivation": return "تحفيز";
            case "Wisdom": return "حكمة";
            case "Life": return "الحياة";
            case "Love": return "الحب";
            case "Humor": return "فكاهة";
            case "Favorites": return "المفضلة";
            default: return key;
        }
    }

    public static String formatted(int i, boolean ar) {
        String second = secondary(i, ar);
        if (!OTHER.equals(entry(i)[TYPE])) {
            return primary(i, ar) + (second.isEmpty() ? "" : "\n" + second)
                    + "\n— " + author(i, ar);
        }
        return "\u201C" + primary(i, ar) + "\u201D"
                + (second.isEmpty() ? "" : "\n\n\u201C" + second + "\u201D")
                + "\n— " + author(i, ar);
    }
}

package com.jewelry.backend.config;

import com.jewelry.backend.entity.JournalArticle;
import com.jewelry.backend.repository.JournalArticleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Seeds the Journal's first six buying guides as published
 * {@code JournalArticle} rows, so the guides that used to be typed into the
 * storefront's code are not lost now that staff write them in the Admin.
 * Called from DataInitializer.
 *
 * It inserts only into an empty table: once any guide exists (seeded or
 * written by staff) later starts do nothing, so an edited or deleted guide is
 * never put back while at least one guide remains.
 *
 * The bodies use the plain-text format described on {@link JournalArticle}:
 * a line starting with "## " is a section heading and a blank line separates
 * paragraphs. Content rules (see AGENTS.md): general, conservative gemmology
 * only, no promise that a stone is certified, and astrological use described
 * as tradition, never as a result.
 */
@Component
public class JournalSeeder {

    private static final Logger LOG = Logger.getLogger(JournalSeeder.class.getName());

    @Autowired
    JournalArticleRepository journalArticleRepository;

    /** One seed row. The list is in the order the storefront shows the guides. */
    record Seed(String slug, String title, String summary, String topic, int readingMinutes, String body) {
    }

    static final List<Seed> SEEDS = List.of(
            new Seed("carat-ratti-and-cents-gemstone-weight",
                    "Carat, ratti and cents: how gemstone weight is quoted",
                    "What a carat is, how the traditional ratti relates to it, and how to read the weight on a quote before you compare two stones.",
                    "Weight", 4,
                    """
                    ## The carat is the standard unit

                    Gemstones are weighed in metric carats. One carat is exactly 200 milligrams, so five carats make one gram. The abbreviation is ct, and weights are normally written to two decimal places, for example 3.42 ct.

                    The carat is divided into 100 points, which Indian traders often call cents. A stone described as 50 cents weighs half a carat. Points and cents are mostly used for small stones, and for diamonds in particular.

                    Do not confuse the carat with the karat. The karat, written K or sometimes kt, measures the purity of gold out of 24 parts: 22K gold is 22 parts gold in 24. In India both words are often spelled the same way, so check whether a figure refers to the weight of a stone or to the purity of the metal around it.

                    ## Where the ratti comes from

                    The ratti is a traditional Indian unit of weight. It takes its name from the seed of the gunja plant, which was once used as a counterweight on jewellers' scales because the seeds are fairly uniform. Astrologers still commonly recommend gemstones by ratti, so many buyers arrive with a ratti figure instead of a carat figure.

                    No single definition of the ratti is used across the trade, and conventions differ. In the gemstone trade today one ratti is commonly taken as about 0.91 carat, or roughly 182 milligrams. A lighter ratti of about 0.6 carat, historically used for weighing gold, also appears in some conversion tables. The heavier one is one and a half times the lighter, so the convention matters.

                    Because of this, treat the ratti as a guide and the carat as the measurement. If a seller quotes only in ratti, ask which conversion they are using and ask for the weight in carats as well. A stone recommended at five ratti is about 4.55 carats on the common convention.

                    ## Weight is not the same as size

                    Two stones of the same weight can look quite different in size. Each gem species has its own density, and a denser material packs the same weight into a smaller volume. Ruby and sapphire are denser than emerald, which means a one carat emerald will usually look larger than a one carat sapphire.

                    Cutting matters as well. A deep stone carries much of its weight below the girdle, where you cannot see it once the stone is set. A shallow stone spreads its weight and looks bigger from the top, sometimes at the cost of brilliance. This is why a listing should give the measurements in millimetres as well as the weight. If you are choosing a stone for a ring, the length and width tell you how it will sit on the finger.

                    ## How weight affects price

                    Gemstones are usually priced per carat, and the total is the rate multiplied by the weight. For fine quality stones the rate per carat itself tends to rise with size, because large clean crystals are rarer than small ones. A three carat stone can therefore cost much more than three times a comparable one carat stone.

                    When you compare two quotes, compare like with like: the same species, a similar colour and clarity, the same treatment status, and the weight in carats. A quote in ratti set against a quote in carats is not a fair comparison until both are converted on a stated basis.

                    ## What to ask before you buy

                    Ask for the weight in carats to two decimal places and for the measurements in millimetres. If the weight was recommended to you in ratti, tell the seller the figure and ask them to show the conversion. If the stone is already set in jewellery, its weight can only be estimated, so ask whether the figure was taken before setting.

                    A laboratory report records the weight in carats, which gives you an independent figure to check against the invoice. Keep the invoice, and make sure it states the weight in carats alongside any ratti figure.
                    """),

            new Seed("how-to-judge-an-emerald-panna",
                    "How to judge an emerald (panna)",
                    "Colour comes first, inclusions are normal, and most emeralds are oiled. What to look for and what to ask before you buy.",
                    "Emerald", 4,
                    """
                    ## What an emerald is

                    Emerald is the green variety of the mineral beryl, the same family as aquamarine. Its colour comes from traces of chromium, vanadium or both. In India it is known as panna, and in Vedic tradition it is the stone worn for Mercury (Budh).

                    Emerald rates about 7.5 to 8 on the Mohs scale of hardness, so it resists scratching reasonably well. It is less tough than that figure suggests, because most emeralds contain internal features that leave them more vulnerable to knocks than a ruby or a sapphire.

                    ## Colour comes first

                    Colour is the largest part of an emerald's value. Look at three things: the hue, which ranges from slightly yellowish green through pure green to bluish green; the tone, meaning how light or dark the stone is; and the saturation, meaning how strong the colour is. The most valued stones are a pure to slightly bluish green, medium to medium dark in tone, with strong colour spread evenly across the stone.

                    Very pale stones may be described by laboratories as green beryl instead of emerald, and very dark stones can look lifeless once they are set. Judge colour in daylight as well as under shop lighting, and look at the stone face up, as it will be worn. If you are buying online, ask for a video taken in natural light.

                    ## Clarity: inclusions are normal

                    Almost every natural emerald has inclusions that you can see without magnification. The trade calls them jardin, the French word for garden, because they can look like moss or foliage. An emerald that is completely clean to the eye is rare, and that rarity shows in the price.

                    Do not look for a flawless stone; look at how the inclusions affect it. Fine, scattered inclusions that leave the stone bright are acceptable. Inclusions that make the stone cloudy reduce its beauty, and fractures that reach the surface, especially near the corners or edges, are a durability concern.

                    ## Oiling and other clarity treatments

                    Most emeralds are treated to make surface-reaching fissures less visible. The traditional method fills them with a colourless oil, often cedarwood oil; modern alternatives include resins. The practice is long established and widely accepted in the trade, provided it is disclosed.

                    What matters is the degree. Laboratory reports commonly describe clarity enhancement as none, minor, moderate or significant. A stone with no or minor enhancement is worth considerably more than a similar-looking stone with significant filling, because much of the second stone's apparent clarity comes from the filler. Oils can also dry out or discolour over the years, so an oiled emerald may eventually need to be re-oiled by a professional.

                    Treatments that add colour, such as green-tinted oil or dye, are a different matter and should never be sold without clear disclosure. Ask the seller directly whether the stone has been treated, with what, and to what degree, and have the answer written on the invoice.

                    ## Cut and origin

                    The rectangular step cut with trimmed corners is so closely tied to this gem that it is called the emerald cut. It suits the shape of the rough crystal and shows off colour, and the trimmed corners are less likely to chip. Ovals, cushions, pears and cabochons are also common. Check that the stone is not cut so shallow that you can see straight through its centre.

                    Colombia, Zambia and Brazil are the best known sources. Origin can influence price, but it is an opinion that only a laboratory can give, and a good stone from one country is better than a poor stone from another. Buy the stone, not the name.

                    ## Natural, synthetic and imitation

                    Synthetic emeralds have been grown commercially for decades and have the same composition as natural ones. Imitations such as green glass, dyed stones and assembled stones made of layers are also sold. None of these is a problem when it is described honestly and priced accordingly; the risk is paying a natural price for something else. For any significant purchase, an independent laboratory report is the reliable way to confirm that an emerald is natural and how far it has been enhanced.
                    """),

            new Seed("ruby-and-sapphire-treatments",
                    "Ruby and sapphire treatments, and why disclosure matters",
                    "Heating is routine; diffusion and glass filling are something else entirely. How the main treatments differ and what to ask a seller.",
                    "Ruby and sapphire", 4,
                    """
                    ## One mineral, many colours

                    Ruby and sapphire are the same mineral, corundum. Red corundum is called ruby (manik), and every other colour is called sapphire: blue (neelam), yellow (pukhraj), pink, green, orange and colourless. Corundum rates 9 on the Mohs scale, which makes it one of the hardest gem materials and well suited to daily wear.

                    Fine untreated crystals are scarce, so most of the rubies and sapphires on the market have been treated in some way to improve their colour or clarity. Treatments range from the routine and stable to the drastic, and they change what a stone is worth. That is why you need to know which one you are looking at.

                    ## Heat treatment

                    Heating is by far the most common treatment. The stone is heated to a high temperature to improve its colour, its clarity, or both. Heating can lighten a sapphire that is too dark, deepen one that is too pale, or dissolve the fine needle-like inclusions known as silk that make a stone look cloudy.

                    The result is stable: the colour of a heated ruby or sapphire does not fade with normal wear, and the stone needs no special care. Heat treatment is accepted throughout the trade, on the condition that it is disclosed. A heated stone is still a natural stone. An unheated stone of equal beauty is rarer, however, and commands a higher price, sometimes a much higher one.

                    ## Heating with residues, and diffusion

                    Some rubies are heated together with a flux such as borax, which helps natural fractures to heal and can leave glassy residues inside them. Laboratories report this as heating with residues, usually with an indication of the amount. It is a stronger intervention than simple heating and is priced lower.

                    Diffusion goes further. In lattice diffusion a stone is heated with a colouring element that enters the crystal and changes its colour. With titanium, the added blue colour sits in a thin layer near the surface and can be lost if the stone is repolished. With beryllium, the element travels much deeper, sometimes through the whole stone, and can produce strong yellow, orange and orangey pink colours. Diffusion-treated stones are worth far less than heated-only stones of similar appearance, and beryllium diffusion in particular needs advanced laboratory equipment to detect.

                    ## Glass-filled ruby

                    At the far end of the scale is ruby that has been filled with lead glass. Low-grade, heavily fractured corundum is infused with glass that hides the fractures and makes the material look transparent. The result can contain a great deal of glass, and many laboratories describe it as a composite or manufactured product, not simply as a treated ruby.

                    These stones are inexpensive, which is fine when they are sold as what they are. They are also much less durable than ruby. The glass can be damaged by the heat of a jeweller's torch and by acids, including some household substances such as lemon juice, so they need care in wear and during any repair.

                    ## Why disclosure matters

                    Treatment affects three things: price, durability and care. Two stones can look alike in a photograph and differ many times over in value because one is unheated and the other is diffusion treated or filled. A fair price depends on knowing which is which.

                    It also matters for personal reasons. Many buyers who wear a gemstone on astrological advice are told to choose a natural stone that has not been treated, or one that has only been heated. That is a matter of tradition and of the advice you have been given, and a seller should respect it by telling you plainly what has been done to the stone.

                    ## What to ask

                    Ask whether the stone is natural, and whether it is unheated, heated, or treated in some other way. Ask for the answer in writing on the invoice. Be cautious with words such as 'genuine' or 'real' on their own: a glass-filled ruby contains real ruby, yet it is a very different purchase from an unheated one.

                    Treatment cannot be judged reliably by eye, and often not with a jeweller's loupe either. For a stone of any significant value, or whenever the price depends on the stone being unheated, an independent laboratory report is the way to settle it.
                    """),

            new Seed("how-to-choose-a-yellow-sapphire-pukhraj",
                    "How to choose a yellow sapphire (pukhraj)",
                    "Colour, clarity, treatment and the common look-alikes, with the questions to ask before you buy a pukhraj.",
                    "Yellow sapphire", 4,
                    """
                    ## The stone and its tradition

                    Yellow sapphire is the yellow variety of corundum, the same mineral as ruby and blue sapphire. It is known as pukhraj in Hindi and as pushparagam in much of the south. With a hardness of 9 on the Mohs scale, it stands up well to daily wear in a ring.

                    In Vedic tradition, yellow sapphire is worn for Jupiter (Guru or Brihaspati). It is traditionally set in gold and worn on the index finger, and many people first wear it on a Thursday. These are customs, and practice varies between families and astrologers, so follow the advice you have been given. What a gemstone seller can properly help with is the stone itself: what it is, what has been done to it, and whether the price is fair.

                    ## Colour

                    Yellow sapphires range from a pale lemon through a bright yellow to a deep golden or slightly orangey yellow. Value generally rises with saturation: a vivid, even yellow is worth more than a pale or greyish one. A greenish or brownish tint usually lowers the value.

                    Preferences differ. Some buyers want a lighter, brighter lemon colour; others prefer a rich golden tone. Whichever you choose, check that the colour is even when the stone is viewed face up. Many sapphires show colour zoning, bands of lighter and darker colour, and a well cut stone hides it. Look at the stone in daylight as well as under shop lighting, because warm lighting flatters yellow stones.

                    ## Clarity and cut

                    Yellow sapphires are often cleaner than rubies or emeralds, and stones with no inclusions visible to the unaided eye can be found without great difficulty. That makes obvious inclusions less acceptable here than they would be in an emerald. Fine silk, small crystals and healed fractures are typical natural features; avoid stones with cracks that reach the surface.

                    Cut decides how lively the stone looks. A stone cut too shallow shows a window: a washed-out, see-through patch in the centre where light passes straight through and does not return to your eye. A stone cut very deep carries extra weight that you pay for but cannot see. Ovals and cushions are the most common shapes because they keep the most weight from the rough crystal.

                    ## Treatments

                    Most yellow sapphires on the market have been heated, which is a stable and accepted treatment when it is disclosed. Unheated stones of good colour are rarer and cost more.

                    Two other treatments matter. Beryllium diffusion can turn pale corundum a strong yellow or orange, and such stones are worth far less than heated-only ones. Irradiation can also produce a yellow colour, and that colour may fade on exposure to light. Neither can be identified by eye, which is one reason a laboratory report is worth having for a stone of any size.

                    ## Look-alikes

                    Several yellow stones are sold alongside pukhraj. Citrine, a yellow quartz known in the trade as sunela, is much more affordable and noticeably softer. Yellow topaz is a different mineral again, although the word pukhraj is sometimes loosely translated as topaz. Synthetic yellow sapphire, which has the same composition as the natural stone but is grown in a laboratory, and yellow glass are also common.

                    There is nothing wrong with any of these when they are named correctly and priced accordingly. The problem arises only when one of them is sold as natural yellow sapphire. If the price of a large, clean, vivid stone seems far too low, ask more questions.

                    ## Weight and what to ask

                    Astrologers usually recommend a weight in ratti. The ratti is not a single fixed unit, so ask the seller to state the weight in carats and to show how they converted it. Our guide to carat, ratti and cents in this Journal explains the common convention.

                    Before you buy, ask four things. Is the stone natural? Has it been heated or treated in any other way? What is its weight in carats and its size in millimetres? Can those answers be written on the invoice? If you want independent confirmation, ask for a laboratory report.
                    """),

            new Seed("natural-synthetic-imitation-and-lab-reports",
                    "Natural, synthetic or imitation: what a lab report tells you",
                    "The three words that decide what a stone is, and how to read a gemstone laboratory report, including what it does not say.",
                    "Identification", 4,
                    """
                    ## Three different things

                    A natural gemstone formed in the earth. It may have been cut, polished and treated by people, but the crystal itself grew without human help.

                    A synthetic gemstone, also described as laboratory-grown or created, is made by people and has essentially the same chemical composition, crystal structure and properties as its natural counterpart. A synthetic ruby is ruby in every physical sense; what differs is its origin, how rare it is, and therefore its price. Synthetic ruby and sapphire have been produced for more than a century, and synthetic emerald and laboratory-grown diamond are widely available.

                    An imitation, or simulant, only looks like the gem it copies. It is a different material: glass, cubic zirconia, a dyed stone of another kind, or an assembled stone made by joining layers together. A natural stone can be an imitation too, as when red garnet is offered as ruby.

                    ## Natural does not mean untreated

                    The word natural describes how the stone formed, and says nothing about what happened afterwards. Most natural rubies and sapphires are heated, most natural emeralds are oiled, and some stones are dyed, filled or diffused. A complete description therefore has two parts: whether the stone is natural, and what treatment, if any, it has had. Ask for both.

                    ## What a laboratory report covers

                    A gemmological laboratory examines a stone with instruments and issues a report, often called a certificate in the trade. A typical coloured stone report states the weight in carats, the measurements, the shape and cutting style, the colour, and the identification: the species and variety, such as natural corundum, variety ruby. It then comments on any treatment detected, for example whether there are indications of heating, or the degree of clarity enhancement in an emerald.

                    Some reports also give an opinion on geographic origin, which is usually an optional service. Diamond reports go further and grade colour, clarity and cut on standard scales. Coloured stone reports generally do not grade quality in the same standardised way. Most reports carry a photograph of the stone and a report number, and many laboratories let you verify that number on their website.

                    ## What a report does not tell you

                    A report is not a valuation. It describes the stone and does not put a price on it. It is also an expert opinion, given on the day the stone was examined with the methods then available. Origin in particular is an opinion based on comparing the stone with reference samples, and two laboratories can occasionally disagree.

                    A report describes one specific stone, so check that the stone in front of you is the one described. The weight and measurements should match. Laboratories also differ in their standards and reputation, so it is reasonable to ask which laboratory issued a report and to look that laboratory up yourself.

                    ## When to ask for one

                    A report is most useful when a claim that you cannot check by eye has a large effect on the price: that a ruby or sapphire is unheated, that an emerald has only minor oil, that a stone is natural and not synthetic, or that it comes from a particular country. It is also sensible when you are buying a stone you have not seen in person.

                    For an inexpensive stone, the cost of testing may be out of proportion to the purchase, and a clear written description on the invoice may be enough. Either way, a seller should be willing to state in writing what the stone is and how it has been treated, and should have no objection to independent testing.

                    ## Reading the words on a listing

                    Watch the wording. 'Created', 'lab-grown' and 'synthetic' all mean made by people. 'Simulant' and 'imitation' mean a different material altogether. A colour name used as if it were a gem name, without the word natural, tells you little about what the stone is. If a description leaves you unsure which of the three categories a stone falls into, ask the question directly and keep the reply.
                    """),

            new Seed("caring-for-gemstone-jewellery",
                    "Caring for gemstone jewellery",
                    "Hardness is not the whole story. How to clean, wear and store gemstone jewellery, and which stones need gentler handling.",
                    "Care", 4,
                    """
                    ## Hardness and toughness

                    Two properties decide how a gemstone stands up to wear. Hardness is resistance to scratching, measured on the Mohs scale from 1 to 10. Diamond is 10, ruby and sapphire are 9, emerald is about 7.5 to 8, and quartz gems such as amethyst and citrine are 7. Pearl and coral are far softer.

                    Ordinary household dust contains fine particles of quartz, so stones softer than 7 gradually lose their polish if they are wiped dry or worn roughly. Toughness is a separate matter: it is resistance to chipping and breaking. Emerald is fairly hard but often not very tough because of its inclusions, and even a diamond can chip if it is struck at the wrong angle.

                    ## Everyday cleaning

                    For most transparent gemstones set in gold or platinum, the safe method is the simple one. Soak the piece for a few minutes in lukewarm water with a drop of mild soap, brush gently behind the stone with a soft toothbrush, rinse in clean water and dry with a soft, lint-free cloth. Put the plug in the sink first.

                    Dirt collects underneath a stone, where it blocks light and makes the gem look dull. Regular gentle cleaning does more for a stone's appearance than occasional harsh cleaning.

                    ## Stones that need extra care

                    Emeralds are usually oiled. Hot water, steam, ultrasonic cleaners and strong detergents can remove the oil and make fissures more visible, so clean an emerald briefly with lukewarm water and a soft cloth, and do not soak it.

                    Pearls and coral are organic and are attacked by acids, perfume, hairspray and perspiration. Put them on after cosmetics and take them off first. Wipe them with a soft damp cloth after wearing, do not soak strung pearls, and have a strand that is worn often restrung from time to time.

                    Opals contain water and can crack if they dry out or meet sudden changes of temperature. Turquoise and other porous stones absorb oils and chemicals and can discolour. Stones whose fractures have been filled, including glass-filled rubies, can be damaged by heat and by acids. For all of these, avoid ultrasonic and steam cleaning and use only a soft damp cloth.

                    ## Wearing

                    Take jewellery off before housework, gardening, the gym and swimming. Chlorine in pools and household bleach can attack the alloys in gold, and a hard knock against a counter or a weight is the usual cause of a chipped stone. Rings take the most punishment, so a softer or more fragile gem is safer in a pendant or earrings than in a ring worn every day.

                    A few gems can fade with long exposure to strong light or heat; kunzite is the best known, and some amethyst is affected too. Do not leave jewellery on a sunny windowsill or a car dashboard.

                    ## Storage

                    Store each piece separately. A diamond will scratch every other gem, and sapphires and rubies will scratch softer stones and the metal of other pieces. Soft pouches or a box with individual compartments work well. Keep pearl strands flat, not hanging, so that the thread does not stretch, and do not keep them in a plastic bag.

                    Fasten chains before you put them away so that they do not tangle.

                    ## Checks and repairs

                    Claws and settings wear thin over time. Every so often, hold a piece close to your ear and tap it gently; if you hear a rattle or see a stone move, stop wearing it and have the setting tightened. It is sensible to have frequently worn pieces checked by a jeweller about once a year.

                    When you hand a piece in for repair or resizing, tell the jeweller what the stones are and whether they have been treated. A jeweller's torch can damage oiled emeralds, opals, pearls and filled stones, and a jeweller who knows can protect or remove them first.
                    """));

    /**
     * Inserts the six guides when the table is empty. A failure is logged and
     * does not stop the shop from starting: the Journal can be filled in from
     * the Admin. Guides saved before a failure are taken out again, so the
     * next start finds the table empty and tries once more.
     */
    public void seed() {
        List<JournalArticle> saved = new ArrayList<>();
        try {
            if (journalArticleRepository.count() > 0) {
                return;
            }
            // The storefront lists guides newest first, so the last seed is
            // saved first and the first seed ends up at the top of the list.
            for (int i = SEEDS.size() - 1; i >= 0; i--) {
                Seed seed = SEEDS.get(i);
                JournalArticle article = new JournalArticle();
                article.setSlug(seed.slug());
                article.setTitle(seed.title());
                article.setSummary(seed.summary());
                article.setTopic(seed.topic());
                article.setReadingMinutes(seed.readingMinutes());
                article.setBody(seed.body().strip());
                article.setPublished(true);
                saved.add(journalArticleRepository.save(article));
            }
            System.out.println("Journal guides initialized: " + saved.size() + " created.");
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not seed the Journal guides", e);
            removeQuietly(saved);
        }
    }

    private void removeQuietly(List<JournalArticle> saved) {
        if (saved.isEmpty()) {
            return;
        }
        try {
            journalArticleRepository.deleteAll(saved);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not remove the partly seeded Journal guides", e);
        }
    }
}

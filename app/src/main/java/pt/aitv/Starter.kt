package pt.aitv

/**
 * Curated offline selection, not a country availability feed. The year is
 * the premiere year, even when Netflix lists a later streaming release.
 * A series has no single runtime. Unknown ratings and runtimes stay at 0.
 */
internal object Starter {
    private val cache=java.util.concurrent.ConcurrentHashMap<String,List<LibraryItem>>()
    val items: List<LibraryItem> get() = cache.computeIfAbsent(Language.tag) {
        val films = Catalogue.films.associateBy { it.id }
        buildList<LibraryItem> {
            fun movie(id: String, year: Int, minutes: Int, original: String, vararg genres: String) {
                val film = films.getValue(id)
                add(LibraryItem(
                    id = "netflix:$id", kind = "movie", title = if(Language.tag.startsWith("pt")) film.name else original.ifBlank {film.name}, originalTitle = original,
                    overview = film.reason, year = year, minutes = minutes, genres = genres.toList(),
                    netflixId = id, provider = "Netflix"
                ))
            }
            movie("81458416", 2022, 139, "Glass Onion: A Knives Out Mystery", "Mistério", "Comédia", "Crime")
            movie("81161626", 2021, 118, "Red Notice", "Ação", "Comédia", "Aventura")
            movie("81309354", 2022, 106, "The Adam Project", "Ficção científica", "Aventura", "Família")
            movie("80230399", 2020, 117, "Extraction", "Ação", "Suspense")
            movie("81277950", 2020, 123, "Enola Holmes", "Mistério", "Aventura", "Drama")
            movie("81399614", 2021, 109, "The Mitchells vs. the Machines", "Animação", "Comédia", "Família")
            movie("81043665", 2022, 122, "Purple Hearts", "Romance", "Drama")
            movie("80196789", 2018, 124, "Bird Box", "Terror", "Suspense", "Ficção científica")
            movie("81252357", 2021, 138, "Don't Look Up", "Comédia", "Ficção científica")
            movie("80183187", 2019, 97, "Klaus", "Animação", "Família", "Comédia")
            movie("81268316", 2023, 144, "La sociedad de la nieve", "Drama", "História", "Aventura")
            movie("81157729", 2024, 131, "Rebel Ridge", "Ação", "Suspense", "Crime")
            movie("80223779", 2019, 137, "Marriage Story", "Drama")
            movie("80175798", 2019, 209, "The Irishman", "Drama", "Crime")
            movie("81498621", 2025, 95, "KPop Demon Hunters", "Animação", "Música", "Fantasia")
            movie("81080637", 2019, 86, "Knock Down the House", "Documentário")
            movie("81001887", 2019, 128, "6 Underground", "Ação", "Aventura")
            movie("80240715", 2018, 135, "Roma", "Drama")

            fun series(title: String, year: Int, summary: String, vararg genres: String, original: String = title) {
                val id = Catalogue.shows.getValue(title)
                add(LibraryItem(
                    id = "netflix:$id", kind = "tv", title = title, originalTitle = original,
                    overview = summary, year = year, genres = genres.toList(),
                    netflixId = id, provider = "Netflix"
                ))
            }
            series("Breaking Bad", 2008,
                tr(R.string.msg_apos_um_diagnostico_grave_um_profess_563),
                "Drama", "Crime", "Suspense")
            series("Trailer Park Boys", 2001,
                tr(R.string.msg_as_camaras_acompanham_os_planos_impr_564),
                "Comédia", "Crime")
            series("Naruto", 2002,
                tr(R.string.msg_o_jovem_naruto_quer_conquistar_o_res_565),
                "Anime", "Animação", "Ação", "Aventura", original = "NARUTO -ナルト-")
            series("Naruto Shippuden", 2007,
                tr(R.string.msg_depois_de_treinar_com_jiraiya_naruto_566),
                "Anime", "Animação", "Ação", "Aventura", original = "ナルト 疾風伝")
            series("Rick and Morty", 2013,
                tr(R.string.msg_morty_acompanha_o_avo_cientista_em_e_567),
                "Animação", "Comédia", "Ficção científica")
            series("The Crown", 2016,
                tr(R.string.msg_uma_dramatizacao_do_reinado_de_isabe_568),
                "Drama", "História")
            series("Stranger Things", 2016,
                tr(R.string.msg_na_pequena_hawkins_dos_anos_80_o_des_569),
                "Ficção científica", "Mistério", "Terror")
            series("Lucifer", 2016,
                tr(R.string.msg_o_diabo_troca_o_inferno_por_los_ange_570),
                "Fantasia", "Crime", "Comédia")
            series("Dark", 2017,
                tr(R.string.msg_o_desaparecimento_de_criancas_em_win_571),
                "Ficção científica", "Mistério", "Drama")
            series("Riverdale", 2017,
                tr(R.string.msg_archie_betty_veronica_e_jughead_inve_572),
                "Drama", "Mistério", "Crime")
            series("Love Alarm", 2019,
                tr(R.string.msg_uma_aplicacao_avisa_quando_alguem_po_573),
                "Romance", "Drama", original = "좋아하면 울리는")
            series("The Umbrella Academy", 2019,
                tr(R.string.msg_irmaos_adotivos_com_superpoderes_vol_574),
                "Fantasia", "Ação", "Ficção científica")
            series("The Witcher", 2019,
                tr(R.string.msg_num_continente_em_guerra_o_cacador_d_575),
                "Fantasia", "Ação", "Aventura")
            series("O Mundo Sombrio de Sabrina", 2018,
                tr(R.string.msg_ao_completar_16_anos_sabrina_ve_a_le_576),
                "Fantasia", "Terror", "Drama", original = "Chilling Adventures of Sabrina")
            series("O Gambito da Rainha", 2020,
                tr(R.string.msg_beth_harmon_aprende_xadrez_num_orfan_577),
                "Drama", original = "The Queen's Gambit")
            series("Locke & Key", 2020,
                tr(R.string.msg_depois_da_morte_do_pai_tres_irmaos_e_578),
                "Fantasia", "Mistério", "Terror")
            series("Cobra Kai", 2018,
                tr(R.string.msg_johnny_reabre_o_dojo_cobra_kai_e_rea_579),
                "Ação", "Drama", "Comédia")
            series("Round 6", 2021,
                tr(R.string.msg_centenas_de_pessoas_endividadas_acei_580),
                "Suspense", "Drama", "Ação", original = "오징어 게임")
            series("Wandinha", 2022,
                tr(R.string.msg_na_escola_de_nunca_mais_a_filha_dos_581),
                "Mistério", "Fantasia", "Comédia", original = "Wednesday")
        }
    }
}

package pt.aitv

/**
 * Curated offline selection, not a country availability feed. The year is
 * the premiere year, even when Netflix lists a later streaming release.
 * A series has no single runtime. Unknown ratings and runtimes stay at 0.
 */
internal object Starter {
    val items: List<LibraryItem> by lazy {
        val films = Catalogue.films.associateBy { it.id }
        buildList<LibraryItem> {
            fun movie(id: String, year: Int, minutes: Int, original: String, vararg genres: String) {
                val film = films.getValue(id)
                add(LibraryItem(
                    id = "netflix:$id", kind = "movie", title = film.name, originalTitle = original,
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
                "Após um diagnóstico grave, um professor de química entra no tráfico de drogas com um antigo aluno.",
                "Drama", "Crime", "Suspense")
            series("Trailer Park Boys", 2001,
                "As câmaras acompanham os planos improváveis de Ricky, Julian e Bubbles para ganhar dinheiro em Sunnyvale.",
                "Comédia", "Crime")
            series("Naruto", 2002,
                "O jovem Naruto quer conquistar o respeito da Aldeia da Folha e um dia tornar-se Hokage.",
                "Anime", "Animação", "Ação", "Aventura", original = "NARUTO -ナルト-")
            series("Naruto Shippuden", 2007,
                "Depois de treinar com Jiraiya, Naruto volta à aldeia e enfrenta a Akatsuki enquanto procura Sasuke.",
                "Anime", "Animação", "Ação", "Aventura", original = "ナルト 疾風伝")
            series("Rick and Morty", 2013,
                "Morty acompanha o avô cientista em experiências que os levam a mundos paralelos e complicam a vida em família.",
                "Animação", "Comédia", "Ficção científica")
            series("The Crown", 2016,
                "Uma dramatização do reinado de Isabel II acompanha crises políticas e conflitos familiares nos bastidores da monarquia britânica.",
                "Drama", "História")
            series("Stranger Things", 2016,
                "Na pequena Hawkins dos anos 80, o desaparecimento de Will leva os amigos a um laboratório secreto e ao Mundo Invertido.",
                "Ficção científica", "Mistério", "Terror")
            series("Lucifer", 2016,
                "O diabo troca o inferno por Los Angeles e descobre o prazer de resolver crimes com uma detetive.",
                "Fantasia", "Crime", "Comédia")
            series("Dark", 2017,
                "O desaparecimento de crianças em Winden liga quatro famílias num mistério que atravessa gerações e viagens no tempo.",
                "Ficção científica", "Mistério", "Drama")
            series("Riverdale", 2017,
                "Archie, Betty, Veronica e Jughead investigam a morte de um colega e descobrem segredos das famílias da cidade.",
                "Drama", "Mistério", "Crime")
            series("Love Alarm", 2019,
                "Uma aplicação avisa quando alguém por perto sente atração pelo utilizador. Jojo tenta perceber o que sente por dois amigos.",
                "Romance", "Drama", original = "좋아하면 울리는")
            series("The Umbrella Academy", 2019,
                "Irmãos adotivos com superpoderes voltam a reunir-se após a morte do pai e tentam impedir o fim do mundo.",
                "Fantasia", "Ação", "Ficção científica")
            series("The Witcher", 2019,
                "Num continente em guerra, o caçador de monstros Geralt cruza o caminho da feiticeira Yennefer e da princesa Ciri.",
                "Fantasia", "Ação", "Aventura")
            series("O Mundo Sombrio de Sabrina", 2018,
                "Ao completar 16 anos, Sabrina vê a lealdade à família de bruxas entrar em conflito com a vida entre humanos.",
                "Fantasia", "Terror", "Drama", original = "Chilling Adventures of Sabrina")
            series("O Gambito da Rainha", 2020,
                "Beth Harmon aprende xadrez num orfanato e enfrenta os melhores jogadores do mundo enquanto luta contra a dependência.",
                "Drama", original = "The Queen's Gambit")
            series("Locke & Key", 2020,
                "Depois da morte do pai, três irmãos encontram chaves mágicas na antiga casa da família. Outra presença também as procura.",
                "Fantasia", "Mistério", "Terror")
            series("Cobra Kai", 2018,
                "Johnny reabre o dojo Cobra Kai e reacende a rivalidade com Daniel. Os seus alunos levam o conflito para a escola.",
                "Ação", "Drama", "Comédia")
            series("Round 6", 2021,
                "Centenas de pessoas endividadas aceitam competir por um prémio milionário em jogos infantis com consequências mortais.",
                "Suspense", "Drama", "Ação", original = "오징어 게임")
            series("Wandinha", 2022,
                "Na escola de Nunca Mais, a filha dos Addams investiga ataques misteriosos e tenta compreender as suas visões.",
                "Mistério", "Fantasia", "Comédia", original = "Wednesday")
        }
    }
}

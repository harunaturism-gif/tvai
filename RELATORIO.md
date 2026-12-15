# Relatório técnico da Beta 0.4

**AI TV Assistant** é a aplicação de telemóvel. **AI TV Companion** é o complemento opcional para a televisão. Ambos são APK de distribuição com assinatura própria da beta. O telemóvel suporta Android 8 ou superior. O complemento requer Android 9 ou superior. O objetivo é uma TCL com Android TV Remote Service v2. Roku TV e plataformas proprietárias da TCL ficam fora do âmbito.

## Evidência e alcance dos testes

**82 testes Android/JVM e 10 do servidor passaram, sem falhas ou exclusões.** O projeto inclui os resultados JUnit em `verificacao-0.4/testes` e dez renderizações em `verificacao-0.4/layout`. Os XML preservam os casos e tempos sem identificar o computador ou incluir as saídas de consola.

| Grupo | Testes | Cobertura |
|---|---:|---|
| PlannerTest | 22 | Pedidos iniciais e frases das capturas em português e inglês |
| RecommendationTest | 11 | Preferências, contexto, ambiguidades, pesquisa de episódios e segunda tentativa |
| AgentTest | 7 | Funções, tratamento de erros, configuração e alarme |
| FlowTest | 4 | Pedidos HTTP intercetados, ferramentas, mensagens Remote v2 e observação simulada do volume |
| ProtocolTest, ClientIdentityTest, BridgeTest | 6 | Protocolo, TLS mútuo local com identidade restaurada, autenticação do complemento |
| LayoutTest, LaunchTest | 9 | Composição dos ecrãs, arranque da MainActivity, introdução de texto, botão de abertura e leitura do formato antigo do histórico |
| LibraryTest | 10 | Regiões, agendamento, cache em disco, respostas simuladas do TMDB e servidor, erros de acesso e limites de utilização |
| SceneIndexTest | 4 | Pistas em português e inglês, ambiguidades, verificação do índice e das 67 cenas |
| PicksTest | 5 | Duração, classificação, géneros, memória entre fontes, cena com negação e denominador da taxa |
| CatalogAgentTest | 4 | Contrato com o servidor, escolha da IA, limites das ferramentas, persistência dos modelos de memória |
| Servidor Python | 10 | Controlo de acesso, falhas dos fornecedores, consumo do proxy, agendamento, publicação e recuperação dos dados |

## O que muda na 0.4

**Catálogo regional.** O app usa a seleção local, o TMDB direto ou o servidor em `server/`. No modo direto obtém uma página de filmes e outra de séries, até 40 títulos. Consulta os detalhes de cada item, até 42 pedidos no total. No servidor o operador pode configurar de uma a três páginas por tipo e de um a doze países. As consultas filtram o fornecedor Netflix, modalidade por subscrição e região. Há 36 mapeamentos locais entre os dois sistemas de identificação por tipo, identificador TMDB e ano. O servidor pode ampliar a tabela sem alterar o APK. Títulos sem um identificador confirmado dependem de pesquisa. O catálogo não conhece o perfil, a subscrição nem o histórico de visualização da conta.

**Sincronização.** O JobScheduler pede rede e tem período de 24 horas, com persistência após reinício. O intérprete recebe indicação de dados antigos após 24 horas. A cache privada do Android tem substituição atómica e rejeita outro país ou uma versão mais antiga. Ao trocar de configuração o app remove a cache anterior. O servidor mantém o último resultado em SQLite. Uma falha pode deixar a disponibilidade desatualizada. O teste valida os parâmetros do JobScheduler e a recuperação de dados em disco. Não decorreu um dia real de uso nem se testaram as políticas de bateria do fabricante.

**Pesquisa e memória.** `search_catalog` devolve até 16 candidatos classificados com géneros, duração, avaliação e sinopse curta. O modelo externo pode inferir temas a partir do pedido, ler as sinopses e escolher um resultado por nome ou identificador com `recommend_movie`. Os pedidos de seleção passam pelos filtros locais e exclusões. A escolha tem de corresponder a um registo da seleção ou o app usa a classificação local. A pesquisa por texto na grelha é literal. O modo local recorre a termos, sinónimos, preferências e contexto recente. As escolhas de géneros, títulos favoritos e ocultos são explícitas e ficam guardadas em armazenamento cifrado. O app não treina modelos com os hábitos de visualização.

**Cenas.** `find_scene` pesquisa pistas de 906 episódios em 19 séries. O índice local inclui 67 acontecimentos com correspondência por termos distintivos. A busca por semelhança ajuda a escolher entre candidatos. Exemplos incluem a dança da Wandinha no baile e a pizza no telhado em Breaking Bad. Uma regra antiga para o Asuma ignorava uma negação. O teste de regressão verifica que perguntar pelo episódio em que o Asuma não morre não devolve a correspondência exata da sua morte. O índice local de episódios não muda com a sincronização diária. Os resultados podem variar com a numeração regional.

**Métricas.** Cada mensagem do chat com um pedido de reprodução transmitido pode receber uma avaliação. Um envio para pesquisa com intenção de reprodução pode terminar apenas na lista de resultados. A taxa corresponde a respostas positivas divididas por todas as respostas, arredondada ao inteiro mais próximo. As respostas em falta são mostradas separadamente. A janela guarda as últimas 200 tentativas, sem incluir teclas do comando manual. Uma resposta pode ser corrigida. O contador usa identificadores aleatórios ligados às respetivas mensagens e não envia telemetria.

**Servidor.** O pacote inclui código, testes, Docker Compose, Caddy e instruções para instalação própria. O proxy da OpenAI é opcional. O servidor exige um token de dispositivo, com permissões distintas para catálogo e chat. Testes locais com Uvicorn e em Docker verificaram o estado HTTP 200 para saúde, 401 para pedidos sem token e 404 para modelo não autorizado. Os pedidos de terceiros foram simulados. A amostra JSON lida pelo teste Android foi produzida pelo servidor com TMDB simulado. Não se publicou um domínio, não se contrataram licenças e não há credenciais reais no pacote. A verificação de HTTPS num servidor público e a confirmação de disponibilidade na conta Netflix ficam fora destes testes.

## Testes dos pedidos de voz e texto após transcrição

No teste de integração, uma resposta simulada no formato da OpenAI escolheu *Enola Holmes* e pediu volume 15. O executor enviou a abertura da Netflix e o link do filme, recebeu duas atualizações simuladas de volume a partir de 17 e confirmou o valor final. A resposta em texto livre do modelo não substituiu os resultados das ferramentas. Noutro teste, um pedido mal interpretado pelo modelo como pesquisa de «no episódio pra mim» foi convertido em Reproduzir.

Para séries, `list_episodes` e `open_episode` usam um índice parcial com 906 episódios de 19 séries. O ficheiro `app/src/main/resources/aitv-episodes.tsv` contém por linha o identificador e nome da série, temporada, posição na temporada, número apresentado, identificador do vídeo e título. Foi criado a partir dos metadados visíveis nas páginas públicas da Netflix. Estas páginas podem mostrar apenas parte de uma temporada. O modelo pode errar a correspondência entre uma cena e um episódio mesmo que o número exista.

O teste sobre o Asuma reproduziu uma resposta HTTP 429 de quota esgotada. O modo local identificou a despedida em *Naruto Shippuden*, episódio 80, «Últimas palavras», T4E9 na ordenação consultada. A luta com Hidan começa antes. As páginas da Netflix [no Brasil](https://www.netflix.com/br/title/80000603) e [em Portugal](https://www.netflix.com/pt/title/80000603) associavam o vídeo a `80022541`. O teste verificou o envio de [um link do episódio](https://www.netflix.com/watch/80022541?source=30) sem uma tecla genérica de reprodução que pudesse retomar outro episódio. «Tenta de novo» permite usar o caminho alternativo `/title/`. A Netflix pode redirecionar para a série ou seleção de perfil. Se faltar uma temporada ou correspondência, o assistente pode pedir mais informação ou indicar a limitação.

No teste da atividade principal, sem TV associada, o pedido digitado «me indica um filme de terror» devolveu *Bird Box*. O botão **Abrir na TV** pediu o emparelhamento. O teste de migração leu mensagens antigas sem o campo do fornecedor e preservou a aplicação e o título. A configuração guardada no aparelho não foi acedida.

## Distribuição e limites

A atualização do telemóvel usa o pacote `pt.aitv.assistant`, versão `0.4-beta`, código 6. A versão 0.3 tinha o código 5. O certificado SHA-256 de ambas é `68a6cd1bfe1eea3cf73ef59cd36b476c77b022def1af682e5402afb66a05766a`. O APK do telemóvel tem assinatura v2. O módulo opcional da TV continua em 0.1. A atualização não requer alterações na televisão.

| Área | Verificação | Limite |
|---|---|---|
| Compilação | SDK 35, Gradle 8.10.2, AGP 8.7.3, Kotlin 2.0.21, JDK 21 e lint vital. Minificação desativada nesta beta. Verificação de APK e assinatura com as ferramentas do SDK. | Distribuição direta. Sem publicação na Play Store. |
| Comandos | Testes JUnit com os dez pedidos e variantes PT, BR e EN, incluindo o exemplo longo. | Validam as ações planeadas. Não confirmam mudanças numa TV física. |
| Agente | Respostas simuladas de chamadas de ferramentas, uso do resultado anterior, falha a meio, alternativa local e rejeição de endereços inseguros. | As respostas da API e o estado da TV foram simulados. A chave OpenAI do utilizador está no telemóvel. |
| Protocolo | Pacotes independentes de referência gerados com androidtvremote2 0.3.3, negociação, PIN, resposta ao ping, teclas, IME, links, volume e rejeição de pacotes excessivos. | Não houve sessão TLS com uma TCL física. |
| Temporizador | Persistência e cancelamento com AlarmManager simulado em Robolectric. | Sem ensaio físico em Doze, reinício ou falha prolongada de Wi-Fi. |
| Interface | Navegação e renderização nativa do Compose em Robolectric, API 34. Foram revistos chat, comando, temporizador, definições e gestão de TVs. | Foram corrigidos cortes em 320 × 568 dp e revisto o modo horizontal 740 × 360 dp. A referência vertical é 390 × 844 dp. Sem avaliação com utilizadores. |

O Android Keystore não está disponível no ambiente de simulação. Os testes cobrem a serialização das preferências e o comportamento em memória. A persistência cifrada entre reinícios requer confirmação num dispositivo. Não houve instalação física em telemóvel ou TCL, validação por voz, sessão HID real ou ensaio de reprodução em contas de streaming. A assinatura válida e os testes automatizados não demonstram por si só a compatibilidade de um firmware específico.

## Resultado esperado do interpretador local

| Entrada | Ações testadas por ordem |
|---|---|
| Abre a Netflix. | Abrir Netflix |
| Coloca Trailer Park Boys a dar. | Abrir título no contexto Netflix e tentar reproduzir |
| Mete o volume a 20. | Pedir o nível 20 |
| Baixa um pouco o volume. | Reduzir dois níveis |
| Pausa. | Enviar pausa |
| Desliga daqui a 30 minutos. | Agendar para 30 minutos |
| Cancela o temporizador. | Cancelar o alarme |
| Abre o YouTube e procura vídeos de jiu-jitsu. | Abrir YouTube e pesquisar jiu-jitsu |
| Volta para onde estava. | Enviar Voltar |
| Abre a Netflix, coloca Trailer Park Boys, baixa o volume e desliga daqui a uma hora. | Abrir Netflix, abrir o título, reduzir dois níveis e agendar 60 minutos |

O intérprete local utiliza regras limitadas. Uma frase ambígua pode ser interpretada parcialmente. Em modo externo o modelo escolhe funções com argumentos estruturados. A aplicação devolve os resultados ao modelo durante a execução, limita repetições e apresenta as observações do executor. Uma resposta em prosa do modelo não é usada como prova de sucesso. A falha do modelo antes da primeira ferramenta permite recorrer ao modo local. Após uma falha posterior, o agente evita repetir as ações já enviadas e pode completar passos independentes identificados localmente. O cancelamento não desfaz comandos já transmitidos.

## Capacidades reais

- **Rede e emparelhamento.** NSD procura `_androidtvremote2._tcp.`. Alternativa manual por IPv4 privado. Polo em TLS na porta 6467 e controlo autenticado em 6466 ou porta anunciada. O PIN serve para estabelecer confiança na primeira ligação. A chave pública é verificada nas ligações seguintes. Reconexão periódica em primeiro plano e ao executar comandos. O firmware pode retirar o serviço de rede durante a suspensão.
- **Energia e áudio.** Wake e Sleep dependem do hardware. Não existe interruptor de alimentação física por software. O volume absoluto usa passos limitados guiados por leituras da TV. Para se não ajustar o volume às cegas, o modo absoluto para quando não há dados. Recetores externos, HDMI-CEC e barras de som podem mudar o comportamento. O controlo de som usa a tecla de alternância disponível.
- **Aplicações.** Deep links para Netflix, YouTube, Prime Video e Disney+. O título Trailer Park Boys usa o identificador Netflix 70153385 e o parâmetro source=30. Outros títulos dependem de pesquisa, identificador conhecido ou elementos acessíveis. Não há catálogo completo. O complemento tenta abrir o pacote da TV, usar a pesquisa visível e selecionar uma correspondência exata. Sem correspondência, o pedido pode terminar na pesquisa. Algumas apps personalizam o teclado ou omitem dados de acessibilidade.
- **Verificação.** A app pode observar energia, volume, silêncio e pacote ativo quando a TV os anuncia. O complemento pode indicar atividade de áudio, que não prova qual o vídeo em reprodução. Uma tecla enviada é reportada como tal. A abertura de uma aplicação não prova a reprodução de um episódio. Sair usa Início. O Android não disponibiliza encerramento forçado de apps de terceiros a um comando comum.
- **Temporizador.** Existe um temporizador de cada vez. Um agendamento aceite pelo complemento fica na TV. Caso contrário fica no telefone com AlarmManager, recetor de arranque, wake lock limitado, até duas novas tentativas e limite de atraso de 15 minutos. O sistema pode agrupar alarmes inexatos, cortar a rede ou suspender o processo. Uma paragem forçada ou revogação de permissões pode interromper os alarmes. O cancelamento remoto exige confirmação do complemento. Um alarme local da TV usa a ação de acessibilidade de bloquear o ecrã, cujo efeito depende do firmware.
- **Acesso do complemento.** Ao ser autorizado, escuta na interface privada Wi-Fi ou Ethernet na porta TCP 38746, usa um segredo aleatório de 128 bits e mensagens autenticadas AES-GCM com desafio novo por sessão. O serviço restringe a procura de controlos às quatro aplicações. Não encaminhe essa porta para a internet. Redes partilhadas, VPN, interfaces com nomes não convencionais ou isolamento de clientes podem impedir o funcionamento.

## Permissões e alternativas avaliadas

| Mecanismo | No telemóvel | Na TV |
|---|---|---|
| Rede local e NSD | Internet, estado da rede e Wi-Fi, multicast para descoberta. | Remote Service do sistema. O complemento usa sockets na rede privada. |
| Bluetooth | Permissão de ligação a dispositivos associados a partir de Android 12. Perfil HID opcional em primeiro plano. | A TV tem de aceitar um teclado Bluetooth. |
| Voz | Intent para o reconhecedor do Android. A app não grava áudio diretamente. | Não necessita de microfone da TV. |
| Alarmes e segundo plano | Acesso especial para alarmes exatos quando disponível, recetor de arranque e wake lock temporário. | Permissões independentes de alarme e arranque no complemento. |
| Acessibilidade | Nenhum serviço de acessibilidade no telefone. | Ativação manual, leitura de controlos e bloqueio. Pode haver restrições para APK instalados por fora da loja. |
| Package Manager e Intents | O telefone só vê os seus próprios pacotes. | Consultas restritas aos quatro pacotes e Intents Leanback. |
| Media Sessions | Uma sessão local do telemóvel não governa a TV. | Sem acesso geral a sessões alheias. Usam-se teclas e o indicador de áudio. |
| Foreground Service | O alarme não requer manter um serviço permanente. | O serviço de acessibilidade tem ciclo de vida gerido pelo Android. |
| Captura e UI Automator | Sem MediaProjection, capturas externas ou UI Automator em produção. Os PNG do projeto são renderizações de teste da própria app. | Sem captura de imagem e sem contornar superfícies protegidas. |
| ADB wireless | Avaliado, sem cliente ADB nesta versão. Exigiria autorização separada e concederia acesso de depuração mais amplo. | Não é necessário ativar depuração. |
| Google Cast | Avaliado, sem emissor Cast nesta versão. Requer recetor e sessão compatíveis, não oferece navegação geral pelo sistema. | O controlo usa Remote Service e, opcionalmente, o complemento. |

## Referências consultadas

- [TMDB Discover de filmes](https://developer.themoviedb.org/reference/discover-movie), [séries](https://developer.themoviedb.org/reference/discover-tv), [atribuição JustWatch](https://developer.themoviedb.org/reference/movie-watch-providers) e [condições de utilização do TMDB](https://developer.themoviedb.org/docs/faq).
- [Agendamento com JobScheduler](https://developer.android.com/reference/android/app/job/JobScheduler).

- [androidtvremote2 no PyPI](https://pypi.org/project/androidtvremote2/0.3.3/) e [código do projeto](https://github.com/tronikos/androidtvremote2). Implementação Kotlin independente do subconjunto usado, com protobuf-javalite. O protocolo é baseado em interoperabilidade comunitária e pode mudar.
- [Android TV Remote e deep links no Home Assistant](https://www.home-assistant.io/integrations/androidtv_remote/) e [página do título Netflix](https://www.netflix.com/title/70153385).
- [Network Service Discovery](https://developer.android.com/develop/connectivity/wifi/use-nsd), [alarmes](https://developer.android.com/develop/background-work/services/alarms/schedule), [serviços em primeiro plano](https://developer.android.com/develop/background-work/services/fgs/service-types), [KeyEvent](https://developer.android.com/reference/android/view/KeyEvent).
- [AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService), [Bluetooth HID](https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice), [permissões Bluetooth](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions), [ADB](https://developer.android.com/tools/adb), [Google Cast](https://developers.google.com/cast/docs/android_sender/integrate).
- [OpenAI function calling](https://platform.openai.com/docs/guides/function-calling) e [Gemini com a interface OpenAI](https://ai.google.dev/gemini-api/docs/openai).

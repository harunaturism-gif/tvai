# TVAI 0.5 • Relatório técnico

Este documento distingue a compilação e os testes reproduzíveis da validação em equipamento real. Não houve ligação a uma TCL física, acesso ao telemóvel emparelhado ou uso de chaves de produção. Nenhum servidor foi contratado e nenhum plano de faturação foi ativado.

## Energia e temporizador

A 0.4 enviava KEYCODE_SLEEP (223). A implementação de referência [Home Assistant Android TV Remote](https://github.com/home-assistant/core/blob/dev/homeassistant/components/androidtv_remote/remote.py) verifica a energia antes de enviar POWER. A biblioteca [androidtvremote2](https://github.com/tronikos/androidtvremote2) documenta as mensagens e as teclas do protocolo. O app oficial é fechado. Não houve captura do tráfego da aplicação Google TV.

**Decisão**. Usar uma única tecla curta KEYCODE_POWER (26) só após a sessão autenticada anunciar que a TV está ligada. Exigir suporte às teclas e conferir novamente o estado antes de escrever. O botão manual, a ferramenta power_off e o alarme usam `Power.off`. Há exclusão mútua e proteção contra repetição rápida. Se o estado for desconhecido, não se envia a tecla. A resposta desligada do protocolo é a única confirmação positiva após o envio. Um erro ou perda de TLS não confirma o estado.

**Limite físico**. POWER é uma tecla de alternância. A verificação reduz o risco de ligar uma TV desligada, mas não torna a tecla idempotente. Pode haver mudança externa entre leitura e envio. O Remote v2 não oferece um RPC universal para cortar energia nem distingue com certeza standby de desligamento profundo. A configuração de arranque rápido do fabricante pode alterar o resultado. O desligamento físico pedido pelo utilizador permanece por validar.

O temporizador usa AlarmManager RTC_WAKEUP, alarme exato quando autorizado e aproximado caso contrário. Mantém o prazo e a identidade da TV em disco, recupera no arranque, atualização do APK ou concessão de alarmes exatos e usa um wake lock limitado durante a execução. O recetor reabre TLS e verifica a identidade guardada em vez de usar a TV selecionada mais recentemente. Revalida cancelamento e prazo, regista a tentativa antes da escrita e evita repetir uma transmissão incerta. Até duas novas tentativas de ligação e uma janela de 15 minutos limitam atrasos. Há apenas um alarme ativo. O Wi-Fi, o estado de bateria, o desbloqueio após reinício, Doze e as políticas do fabricante condicionam a entrega. Não há execução na TV. [Alarmes Android](https://developer.android.com/develop/background-work/services/alarms/schedule).

## Ligação e segurança

- Identidade e dados da 0.4 mantidos. `pt.aitv.assistant`, código 7, armazenamento AES-GCM com Android Keystore, PIN Polo, certificados RSA e pinning do certificado da TV. Os campos anteriores e as chaves de armazenamento mantêm-se. Há novos valores independentes para perfil, preferência de modelo e diagnósticos. O leitor de histórico aceita linhas antigas sem fornecedor.
- NSD `_androidtvremote2._tcp.` e sockets na rota Wi-Fi privada IPv4. PIN na porta 6467 e sessão na porta anunciada, normalmente 6466. Um novo endereço com o mesmo nome só substitui o anterior após autenticação. A filtragem por IP evita duplicação durante a descoberta normal. Redes segmentadas, nomes alterados, tráfego multicast bloqueado e troca simultânea de IP entre TVs podem exigir nova seleção ou emparelhamento.
- O fluxo do telemóvel não usa Bluetooth, Companion, ADB, root ou acessibilidade da TV. A interface de controlo depende das capacidades negociadas e das apps instaladas. O módulo histórico de TV não é distribuído.
- Cada resultado deve ser lido literalmente. «Em primeiro plano» descreve a app, «pedido enviado» descreve a transmissão e «por confirmar» indica ausência de evidência do vídeo. Mudanças de volume usam estado recebido quando disponível. O encerramento normal devolve ao início e pode deixar processos ativos.
- **Saltar introdução ou resumo** devolve indisponibilidade e orientação para OK com confirmação visual pelo utilizador. Remote v2 não revela o foco de um botão Netflix. Não se usa avanço rápido, OK automático, captura de ecrã nem medição por tempo. Avançar, procurar um instante e pedir o próximo episódio são pedidos separados. Só se pode abrir um próximo episódio inequívoco com identificação suficiente.
- Os diagnósticos limitam-se às últimas 120 entradas com operação, tempo decorrido, classe do erro ou código HTTP, motor e classificação do resultado. O relatório omite argumentos, títulos, URLs, mensagens brutas, TV, IP, PIN e tokens. O classificador textual de diagnóstico é auxiliar e pode marcar um resultado não reconhecido como informação. O relatório não substitui evidência de reprodução.

## Agente e UX

O ViewModel conserva conversas e seleção. `Routing` e `Planner` resolvem ações nativas, `MediaRequest` e `MediaTurn` mantêm o contexto de reprodução, `Agent` gere os ciclos com modelos, `Executor` traduz decisões para a sessão e `Streaming` define adaptadores por serviço. São suportadas Netflix, YouTube, Prime Video, Disney+, HBO Max e Spotify em diferentes graus. Links de pesquisa, IME e reprodução variam por serviço. Não são aceites URLs arbitrários fornecidos pelo modelo como endereços de reprodução. Pedidos sensíveis são bloqueados e OK pede confirmação. A proteção não permite a um resultado de catálogo autorizar alterações de energia.

Os comandos locais básicos precedem a IA. Há normalização de acentos e correções de escrita comuns, português e inglês com respostas operacionais em português. Comandos compostos têm limites e uma ação especial pode requerer um turno independente. Para recomendações, a sequência pondera género, descrição, idioma, duração, notas, serviços e histórico, com filtros de títulos ocultos e vistos. «Já vi» memoriza a recomendação anterior quando o título está na seleção disponível. Uma mudança de catálogo pode fazer perder a correspondência do cartão anterior. Não há acesso a contas de streaming.

Chat principal em Compose, área de escrita fixa, pesquisa no menu lateral, seleção rápida, temas claro e escuro pelo sistema, Markdown básico para negrito, cabeçalhos e listas. O progresso inclui resultados intermédios das ferramentas, streaming de texto do Nano e eventos SSE no primeiro turno aberto com OpenAI. Respostas estruturadas são reunidas antes da execução. Gemini API e endpoints compatíveis usam JSON. Não se garante compreensão irrestrita sem um modelo.

### Modelos avaliados

| Opção | Utilização e custos técnicos | Português e licença |
| --- | --- | --- |
| Motor Kotlin | Sempre disponível, sem pesos nem chamadas de IA. Adequado a ações curtas e pesquisa lexical. | PT-PT, PT-BR e inglês com regras. Cobertura limitada para conversa aberta. |
| [ML Kit Prompt e AICore](https://developers.google.com/ml-kit/genai/prompt/android) | Implementado com Gemini Nano, verificação de estado e transferência opcional pelo sistema. Execução local sob limites de aparelho, quota e recursos. | O idioma e a qualidade dependem do modelo fornecido pela Google. Rever termos do SDK e da API antes de publicar. |
| [LiteRT-LM](https://ai.google.dev/edge/litert-lm/overview) com [Gemma](https://ai.google.dev/gemma/terms) | Alternativa de runtime para pesos próprios. Precisa de gestão de downloads, aceleração, RAM e consumo energético. Não incluída. | Variantes multilingues. Aplicam-se os termos de uso e redistribuição Gemma. |
| [Qwen2.5 1.5B Instruct](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct) | Candidato quantizado para testes futuros. Requer pesos, conversão e validação do runtime. | Multilingue. Esta variante indica Apache 2.0. Verificar cada variante e conversão. |
| [Llama 3.2](https://www.llama.com/llama3_2/license/) | Variantes pequenas de texto. Não incluídas. Memória para contexto e geração adicional aos pesos. | Português entre idiomas suportados. Rever licença comunitária, atribuição e condições comerciais. |

Para dimensionamento, pesos de 1,5 mil milhões de parâmetros a 4 bits ocupariam teoricamente cerca de 750 MB antes de metadados, contexto e buffers. Este cálculo não constitui medição. Não foram medidos RAM, bateria, qualidade de tradução ou velocidade de geração em hardware móvel. O APK não inclui esses pesos.

## Dados e pesquisa de episódios

**TMDB direto**. Pesquisa multi, descoberta paginada, detalhes, vídeos, [ofertas de filmes](https://developer.themoviedb.org/reference/movie-watch-providers), [ofertas de séries](https://developer.themoviedb.org/reference/tv-series-watch-providers) e [temporadas](https://developer.themoviedb.org/reference/tv-season-details). O token TMDB é independente do fornecedor de IA. A aplicação limita a concorrência e enriquece uma amostra de cada página. SQLite usa chave derivada da consulta e país, validade de 24 horas e limite de 180 entradas. A atualização periódica existente por JobScheduler mantém uma amostra regional Netflix. As demais pesquisas são revalidadas sob pedido. O servidor opcional mantém o contrato da 0.4.

As ofertas JustWatch são por país e título. Apenas ofertas incluídas em serviços selecionados ou acessíveis gratuitamente ou com anúncios permitem a seleção automática de uma plataforma compatível. A seleção local prévia pode pesquisar na Netflix com disponibilidade por confirmar. A lista de serviços preferidos é limitada. Não há garantia de áudio, temporada, episódio, subscrição efetiva ou link direto. Créditos e condições de utilização constam do [README](README.md) e da ficha de fontes da app.

**Acontecimentos**. A pesquisa complementar usa termos de 1.276 episódios de nove séries provenientes da TVmaze, expansão de sinónimos, raridade, proximidade, ordem, episódios vizinhos e impressões digitais de citações de artigos disponíveis. O índice é reproduzível com `python3 scripts/index.py DIRETORIO_DE_CACHE`. A consulta TMDB opcional pode comparar uma temporada indicada ou até seis temporadas de uma série identificada, além da página de temporadas. O índice anterior de 906 identificadores e 67 pistas específicas continua a dar suporte a links conhecidos. São conjuntos sobrepostos. Uma semelhança lexical isolada gera candidatos, sem reprodução automática.

A pesquisa tem cobertura semântica limitada. Não é um índice vetorial universal. Os números TVmaze por ano podem divergir das temporadas Netflix. Por exemplo, em Naruto Shippuden, o regresso à vila aparece no episódio absoluto 163 e o confronto prossegue em 164. O catálogo de links da 0.4 tem uma lacuna nesse intervalo. Não se extrapolam IDs em sequência. O utilizador pode procurar a série e selecionar o episódio.

## Media e preparação comercial

O teclado envia RemoteImeBatchEdit com contadores observados e teclas de apagar e confirmar. [Google Cast](https://developers.google.com/cast/docs/media) usa o recetor padrão e seleção explícita. O envio local expõe um único ficheiro por caminho aleatório na interface Wi-Fi privada, HTTP com suporte a intervalos. A sessão, substituição de ficheiro e o prazo de três horas limitam o serviço. Não há TLS nos bytes da mídia. A câmara fornece uma miniatura. Codecs, serviços Google Play e encerramento do processo podem impedir a transmissão.

[MediaProjection](https://developer.android.com/media/grow/media-projection) concede captura após consentimento e impõe requisitos de sessão e serviço em primeiro plano. Sozinha não fornece transporte, codificação ou recetor. A Beta delega ao painel de transmissão do Android. Não captura, inicia ou termina espelhamento diretamente. Sem contorno de DRM.

**Comparação exploratória**. O suporte [Google TV](https://support.google.com/androidtv/answer/6122465) descreve código de emparelhamento e comando. As listagens públicas de [Tuned](https://play.google.com/store/search?q=Tuned%20tv%20remote&c=apps), [Winkmote](https://play.google.com/store/search?q=Winkmote&c=apps) e [Viyo](https://play.google.com/store/search?q=Viyo%20tv&c=apps) destacam teclado, Cast e voz, respetivamente. A pesquisa por Mando devolveu apps homónimas, sem identificação inequívoca. Não houve teste comparativo de utilização nem demonstração de superioridade.

Antes de publicar, rever suporte às políticas Play, requisitos de SDK, alarmes, permissões e dados dos SDKs. Obter aprovação comercial do [TMDB](https://developer.themoviedb.org/docs/faq), rever termos JustWatch, licenças de índices, imagens, marcas e serviços de streaming. Não existe acordo de distribuição com a Netflix. A arquitetura separa acesso ao catálogo, agentes e controlo. Nenhum sistema de publicidade, compra ou subscrição foi ativado.

## Verificação da entrega

**96 testes Android/JVM e 10 do servidor passaram, sem falhas**. A compilação final executou `:app:testDebugUnitTest` e `:app:assembleRelease` com Gradle, incluindo lint vital. Ver [JUnit sem nomes de host](verificacao-0.5/testes/android.xml), [Gradle](verificacao-0.5/testes/gradle.txt), [servidor](verificacao-0.5/testes/server.txt) e [certificado, manifesto e SHA-256](verificacao-0.5/testes/apk.txt).

| Verificação | Evidência | Limite |
| --- | --- | --- |
| Instalação | APK release de 11.777.459 bytes, pacote e atividade de arranque conferidos por aapt, assinatura v2 válida em apksigner e mesmo certificado SHA-256 da 0.4. zipalign, integridade ZIP e índice de episódios conferidos. | Nenhum dispositivo físico conectado para instalar ou migrar dados. |
| Desligar | Pacotes simulados de estado e resposta. Apenas uma tecla 26 SHORT, nenhuma quando o estado é desconhecido ou desligado. | Falta comprovar o efeito no firmware TCL. |
| Alarme | Robolectric com persistência, recuperação por nova instância, mudança de IP, disparo único, três falhas de ligação e cancelamento durante a ligação. | A recuperação foi chamada no teste. O aparelho não foi realmente reiniciado, bloqueado ou colocado em Doze. |
| Chat e interface | Inicialização da Activity, ditado representado pelo botão, submissão escrita, conversa com título visto, pedidos sem TV, seleção de serviço e ferramentas, favoritos, proteção de ações ambíguas, parse SSE e chamadas divididas. | Não houve voz real, inferência Nano, OpenAI, Gemini ou TMDB com chaves reais. |
| Catálogo | Fixtures locais com cinco tipos de oferta, troca BR/PT, cache, episódios, filtros e ausência de link. Falhas e quota simuladas. | A cobertura e os preços atuais por país não foram validados ao vivo. |
| Ligação e Cast | Mensagens protobuf de referência, criptografia e PIN em testes, deduplicação de endereços, avaliações de ligação simuladas, intervalos HTTP. | Faltam teste de descoberta com duas TVs reais, conectividade Wi-Fi sem internet, teclados, câmara, codecs e recetor Cast. |
| Permissões e falhas | O modo sem alarme exato aparece no ambiente virtual, o Nano indisponível deixa o motor nativo operacional. | Recusa manual de permissões e interrupção pelo fabricante precisam de equipamento real. |

**Desempenho medido**. Na JVM de compilação, após 30 iterações de aquecimento, 250 chamadas de planeamento local tiveram mediana de 806 µs e percentil 95 de 3.096 µs (3,096 ms). Isto mede apenas a interpretação de cinco comandos simples repetidos. Exclui o arranque, o desenho da interface, a rede e a reação da TV. Para medir no telemóvel use Exportar diagnóstico.

**Episódios**. O caso de regressão com 30 descrições encontrou a série e o número corretos na primeira posição em 30 casos. Na primeira passagem, 27 ficaram em primeiro lugar e a descrição do regresso à vila ficou fora dos cinco candidatos. Depois foram revistos a expansão de termos, a ordem de sujeito e ação, o contexto dos episódios vizinhos e a comparação de citações. A amostra de desenvolvimento foi construída com o índice e usada para ajustar a classificação. Não mede precisão geral nem taxa de reprodução. [Consultas, posições e tempos](verificacao-0.5/testes/episodios.txt).

**Capturas**. As [16 imagens](verificacao-0.5/layout/) foram renderizadas a partir do Compose em Robolectric, API 34, com dados de teste. A captura de episódios mostra o aviso de falha na gravação cifrada porque o ambiente de teste não disponibilizou o Android Keystore funcional. Não houve substituição por armazenamento de conversas em claro. A gravação cifrada e a migração no telemóvel continuam pendentes de validação.

> Atualização disponível. A [análise da Beta 0.6.1](IA-INTERNA.md) inclui os modelos internos e os resultados mais recentes. Este documento descreve a base 0.6.

# TVAI 0.6 · Relatório de engenharia e validação

## Âmbito e atualização

O ponto de partida é [fee25bf](https://github.com/harunaturism-gif/tvai/commit/fee25bf4ba58aabf43dd3b39838d11c67ea8baca). Mantêm-se o módulo Android original, o Gradle Wrapper, o servidor opcional e o índice de episódios. A versão `0.6-beta` tem código 8, pacote `pt.aitv.assistant`, minSdk 26 e targetSdk 36.

O cofre mantém o package Kotlin, as entradas cifradas e as chaves anteriores. Tema, idioma, atalhos e estado de compra usam entradas adicionais. A estrutura dos dados antigos não exige uma migração destrutiva. A leitura de alarmes legados na TV mantém um aviso. Instale o APK sobre a Beta 0.5 sem limpar dados. Uma atualização física com dados reais permanece por verificar.

## Auditoria funcional

| Situação observada na base | Alteração | Limite |
|---|---|---|
| Acesso indireto através da conversa ou anexos | Seis atalhos no início, editor, menu lateral, ferramentas e páginas dedicadas | A conversa livre continua a exigir texto ou voz |
| Teclas com suporte variável | Interseção de capacidades negociadas e estado da sessão. Gestos, energia e apps em páginas próprias | A TV anuncia grupos de funções. Cada leitor decide se aceita a tecla ou ligação |
| Comandos sequenciais pouco visíveis | Rotinas guardadas, resumo de ações reconhecidas, modo cinema e cancelamento | O interpretador pode omitir palavras desconhecidas. Rever a prévia. Cancelar não desfaz comandos transmitidos |
| TV pode interpretar POWER como alternância | Código 26 só depois de estado ligado e suporte negociado, com proteção contra repetição. Tempo esgotado ou queda de TLS deixa o resultado por confirmar | Sem garantia de corte de alimentação. Standby depende do fabricante |
| Temporizador dependente do telefone | Duração ou próxima hora local, alarme persistente, cancelamento e recuperação. Mantém o alvo por identidade | Exatidão depende da permissão, Doze, reinício, fabricante e Wi-Fi. Sem execução após paragem forçada |
| Procura de títulos e cenas no chat | Formulários sem autorização para operar a televisão, seleção de candidatos, títulos vistos e comparação de ofertas | Sem acesso ao histórico da Netflix, botão de intro ou posição do leitor |
| Comandos de voz dependentes da localidade | Escolha do idioma do reconhecedor separada da interface. Normalização por frase, depois planeamento de ações tipadas | A cobertura local é desigual. Fala livre, sinónimos regionais e pesquisa de cenas são mais limitados fora de português e inglês |
| Ausência de compras e consentimento | Módulo móvel de comércio com separação entre teste e produção | Sem adesão comercial ou receita nesta entrega |

As integrações de TV, seleção de episódios e IA conservam as restrições da [análise anterior](verificacao-0.5/RELATORIO.md). Wi-Fi, PIN, TLS e certificado da TV continuam a ser necessários. A página de energia é condicionada à telemetria disponível. O painel de espelhamento delega a autorização ao Android. Não há captura silenciosa, ADB, Bluetooth ou instalação complementar. O servidor opcional não é necessário para comando, catálogo inicial nem rotinas.

A escolha de idioma usa recursos Android e LocaleManager no Android 13 ou superior. Existe preferência própria em versões anteriores. A compilação desativa a divisão do AAB por idioma. Cada uma das sete variantes contém 683 entradas com a mesma estrutura de argumentos. A tradução inicial recorreu a tradução automática local com revisão parcial. Metadados de terceiros, nomes de episódios, histórico já gravado, diagnósticos técnicos e alguns resultados do motor podem continuar noutro idioma. A paridade de recursos não comprova qualidade linguística completa.

## Monetização e privacidade

- O APK e o AAB entregues utilizam o ID de aplicação e a unidade de demonstração do Google. O ecrã Premium explica o modelo comercial. As compras da beta estão desativadas. Nenhum serviço foi contratado ou faturado.
- A configuração de produção usa Play Billing 8.3.0. O único produto previsto é `tvai_premium`, tipo INAPP, sem consumo. O preço vem do Play Console. O cliente consulta compras ao regressar à app e no restauro, verifica assinatura RSA do recibo, aplicação, produto, estado e token, e solicita confirmação da compra. A confirmação volta a ser tentada em consultas posteriores enquanto pendente.
- Uma leitura válida sem o produto volta a Free, incluindo após uma revogação refletida no Play. Uma falha de ligação conserva o último Premium guardado. Compras pendentes, inválidas ou sem confirmação de estado bloqueiam anúncios. Não há notificações de reembolso em tempo real. A validação local pode ser adulterada num cliente modificado. A [recomendação da Google](https://developer.android.com/google/play/billing/security) é verificar tokens no servidor. Essa garantia e a conciliação de estornos estão pendentes.
- Mobile Ads 25.3.0 e UMP 4.0.0. A única faixa adaptativa é montada no histórico, com separação física dos controlos, depois de determinar Free, confirmar `canRequestAds()` e inicializar o SDK. O banner é destruído quando sai da composição. Sem ecrã inteiro. [Consentimento UMP](https://developers.google.com/admob/android/privacy) e [banners](https://developers.google.com/admob/android/banner) exigem configuração e validação reais. O SDK e permissões declaradas no manifesto continuam presentes nas duas modalidades.
- A funcionalidade base usa armazenamento local. O Android pode enviar o ditado ao reconhecedor escolhido. Um fornecedor externo configurado pode receber texto, contexto e resultados de ferramentas. TMDB recebe país, idioma, pesquisa e credencial de leitura. As respostas de pesquisa são guardadas em SQLite privado com validade de 24 horas. O catálogo pode conservar a última seleção durante falhas. Cast serve temporariamente o ficheiro escolhido ao recetor na rede local. Os SDK de publicidade podem tratar identificadores, informações do dispositivo, interações e diagnósticos. Não são fornecidos argumentos do comando ao banner. O relatório de diagnóstico exporta metadados e tempos, sem texto livre dos pedidos.

## Verificação

**118 testes Android/JVM e 10 do servidor passaram.** A última execução incremental de `:app:testDebugUnitTest :app:assembleRelease :app:bundleRelease` terminou em 55 s, incluindo lint vital de release. O teste de navegação que expirava ao aguardar a resposta do formulário passou a sincronizar a leitura do estado com a árvore do Compose. O conjunto voltou a passar após as correções finais de tradução.

| Área | Evidência | O que fica por provar |
|---|---|---|
| Android e interface | [Relatório XML](verificacao-0.6/testes/android.xml), com 14 testes de layout. Menu, catálogo, temas, atalhos, histórico de recomendações, escolha de episódio, teclado e ausência de controlos de energia sem ligação | Atualização no telefone e utilização prolongada com a TCL, TalkBack e ditado real |
| Idiomas | [Paridade de recursos](verificacao-0.6/testes/idiomas.txt), sugestões e sequências de lançamento, volume e alarme nas sete variantes. Inclui teclado, negação, horários e cancelamento | Cobertura conversacional irrestrita e revisão por falantes nativos |
| Motor local | [250 medições em JVM](verificacao-0.6/testes/episodios.txt) após 30 aquecimentos, cinco comandos, mediana 240 µs, percentil 95 de 352 µs | Não inclui o tempo de rede, TV, renderização ou inferência |
| Cenas | O resultado esperado ficou em primeiro lugar em 30 de 30 exemplos de regressão do índice local. Inclui Pain, Asuma, Rock Lee e a fala de Walter White | Amostra conhecida de desenvolvimento. Não mede a precisão para cenas inéditas nem confirma reprodução |
| TV, energia e dados | Protobuf, PIN, TLS mútuo após restauro, troca de endereço, falhas de alarme, cancelamento e cache regional em ambiente de teste | Nenhum comando foi validado numa TV física nesta entrega. Falta confirmar modos de energia, ecrã bloqueado, IME e Cast |
| Compras e anúncios | Chave RSA efémera e recibos sintéticos. Assinatura modificada, produto, estado, pacote e token errados, acesso sem rede, ausência posterior da compra, consentimento e bloqueio de anúncios | Sem compra, anúncio servido ou decisão de consentimento reais. Teste de política local não valida a loja |
| Servidor opcional | [10 testes Python](verificacao-0.6/testes/servidor.txt) com respostas simuladas para custos, autenticação, quotas, atualização, cache e países | Sem servidor novo, contratação ou teste de serviços de terceiros com credenciais reais |

Abra [a galeria](verificacao-0.6/index.html) após extrair o ZIP. Para repetir a verificação de recursos e imagens execute `python3 scripts/check_locales.py --screens` após os testes Android.

As [capturas](verificacao-0.6/layout/) resultam do código Compose desenhado em Robolectric API 34 com gráficos nativos. Os 63 ficheiros da matriz mostram início, temporizador e Premium em sete variantes e três temas. O modo automático segue o tema claro do teste. Há também um caso de sistema escuro e exemplos em ecrã compacto e horizontal. O comando, teclado, modo cinema e gestos usam uma sessão simulada. Premium é apresentado com o estado visual de teste. Não são fotografias de um telemóvel ou de uma TV ligada.

A verificação do APK inclui `apksigner verify`, comparação do certificado com a 0.5, `aapt dump badging`, permissões finais, integridade ZIP, índice de episódios e `zipalign -c -P 16 4`. Os segmentos LOAD das bibliotecas nativas empacotadas são verificados com `readelf`. O AAB passa por `bundletool validate`, inspeção do manifesto, `jarsigner -verify` e leitura completa das entradas através de JarFile com validação da assinatura e do certificado. O JDK avisa que a cadeia é autossinada, não há carimbo de tempo e o manifesto do AAB não aparece primeiro para leitores sequenciais JarInputStream. Os resultados estão em [APK](verificacao-0.6/testes/apk.txt) e [AAB](verificacao-0.6/testes/aab.txt). A validação do pacote não substitui a instalação.

## Antes da publicação

1. Confirmar no Play Console os [requisitos de API](https://support.google.com/googleplay/android-developer/answer/11926878) e [validade do Billing](https://developer.android.com/google/play/billing/deprecation-faq). A documentação consultada indica API 36 para novas versões móveis a partir de 31 de agosto de 2026 e Billing 8 até 31 de agosto de 2027. O AGP 8.7.3 avisa que foi testado até API 35. Planear atualização do plugin e do wrapper e repetir os testes. Validar também em [dispositivos com páginas de 16 KB](https://developer.android.com/guide/practices/page-sizes).
2. Obter as aprovações comerciais de catálogo. A [FAQ do TMDB](https://developer.themoviedb.org/docs/faq) distingue projeto comercial do acesso de desenvolvimento. Publicidade e compra Premium exigem clarificar direitos de utilização e redistribuição antes de monetizar. Os [watch providers](https://developer.themoviedb.org/reference/movie-watch-providers) exigem atribuição a JustWatch e não concedem automaticamente links de reprodução. Rever termos de imagens, marcas, retenção e cache. O README contém a atribuição do índice CC BY-SA.
3. Publicar política de privacidade acessível na app e na loja. Rever [Segurança dos dados](https://support.google.com/googleplay/android-developer/answer/10787469), declaração de anúncios e AD_ID, SDKs integrados, classificação etária, público, consentimento e restrições regionais. Rever no manifesto as permissões adicionadas pelos SDKs, incluindo FGS. O alarme usa SCHEDULE_EXACT_ALARM com [acesso especial e alternativa aproximada](https://developer.android.com/develop/background-work/services/alarms/schedule).
4. Configurar a oferta comercial, chaves públicas, ID de anúncio, assinatura Play e mensagens UMP. Executar compras de teste, cancelamento, pendência, reembolso, restauro, troca de conta, regresso offline e verificar no tráfego a ausência de pedidos Premium. Executar o plano de [validação física](BACKLOG.md). O AAB desta entrega é de teste e não deve ser promovido diretamente a produção.

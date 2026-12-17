# TVAI 0.6 · Compatibilidade e auditoria de expansão

## Como se decide o que aparece

O nome comercial é insuficiente. Uma TCL pode ter Google TV ou Roku. A ligação Wi-Fi ao Android TV Remote Service v2 fornece uma máscara de funcionalidades. Para o comando, a sessão deve estar pronta. O valor 2 indica teclas, 4 indica IME, 32 indica energia, 64 indica volume e 512 indica ligações para apps. A lista em Energia mostra os grupos negociados. Desligar requer igualmente o estado ligado. Escrever requer um campo compatível na TV. A indicação de ligações para apps não enumera instalações, sessões nem assinaturas. O Google Cast procura recetores em separado.

| Marca ou família | Sistema ou serviço | Comando e energia | Cast e limites |
|---|---|---|---|
| TCL | Android TV ou Google TV | Candidato principal. Negociar funções via PIN | Apenas recetores anunciados |
| Sony Bravia, Philips | Android TV ou Google TV | Mesmo protocolo quando presente | Confirmar firmware e Play Services |
| Xiaomi, Mi Box, Chromecast com Google TV, Google TV Streamer | Android TV ou Google TV | Comando do recetor. A energia do painel também depende de HDMI-CEC | Testar separadamente |
| Hisense, Sharp, Panasonic | Variantes Android TV ou Google TV | Depende do serviço instalado | Verificar em execução |
| TCL e outras | Roku TV | Sem adaptador Roku | Só se houver recetor Cast anunciado |
| Samsung e LG | Tizen e webOS | Sem adaptador de fabricante | Cast independente, quando existir |
| Hisense, Philips | VIDAA, Saphi ou Titan OS | Sem suporte v2 presumido | Idem |
| Amazon | Fire TV | Sem suporte nativo v2 presumido | Idem |
| Chromecast clássico, caixas de áudio | Cast sem Remote Service | Sem comando v2 | Apenas formatos e fluxos aceites pelo recetor |
| Marcas não identificadas | Qualquer | Exigir descoberta ou IP, PIN e negociação real | Nunca inferir pela marca |

Nenhum modelo foi certificado fisicamente nesta execução. Disponibilidade no menu significa que existe um fluxo para ligar, configurar ou utilizar a função. A negociação limita os botões de comando. O protocolo não informa quais teclas cada aplicação aceitará.

## Estado por funcionalidade

O custo indica infraestrutura incremental, sem incluir trabalho de engenharia, energia, dispositivos e Internet. «Local» significa sem serviço pago obrigatório. A coluna de testes indica o que pode ser simulado ou exercitado num emulador, independentemente dos [testes executados](RELATORIO.md).

| Funcionalidade | Estado e viabilidade | Complexidade | Dependência e custo | Emulador e validação adicional |
|---|---|---|---|---|
| Smart Remote | Implementado por capacidades de sessão | Média | v2, local | Máscaras simuláveis. Validar painéis e teclas |
| Sleep Timer e energia | Duração, hora local, recuperação e cancelamento. Recorrência pendente | Alta | AlarmManager, Wi-Fi, local | Relógio e reinício simuláveis. Testar Doze e TCL |
| Smart Routines | Editor, validação, execução e chamada por nome | Média | Plano local limitado | Testar plano e ecrã. Confirmar sequência na TV |
| Movie Night | App, volume e prazo opcionais | Baixa | Mesmas funções da TV, local | Estado simulado e TV necessária |
| Atalhos editáveis | Seis páginas e apps favoritas | Baixa | Cofre local | Sim |
| Pesquisa universal | TMDB por país e fornecedores. Não cobre todos os catálogos privados | Média | Token pessoal, licença comercial a negociar | Respostas simuladas, verificar regiões reais |
| Favoritos de títulos, apps, comandos | Dados locais e rotinas | Baixa | Armazenamento cifrado | Sim |
| Várias televisões | Seleção e identidade por certificado | Média | Rede local, um destino ativo | Simulação parcial, usar duas TVs |
| Touchpad | Eixos dominantes e toque para OK com confirmação | Baixa | Teclas v2, local | Injeção de gestos, testar latência física |
| Voz multilíngue | Ditado do sistema e comandos locais | Média | Reconhecedor e pacotes de idiomas. Pode usar rede | Testar texto em JVM e áudio no aparelho |
| Widget | Acesso ao comando, relógio e teclado | Baixa | AppWidgetProvider, local | Host do lançador, testar redimensionamento |
| Quick Settings Tile | Abre o comando | Baixa | TileService, local | Sistema API 26 e 34+, ecrã bloqueado |
| Agendamento de volume | Experimental, viável com leitura de volume | Média | Alarme separado, limite e confirmação do destino, local | Relógio falso, depois TV e Doze |
| Kids Mode | Experimental. Apenas filtros locais são viáveis sem integração da plataforma | Alta | Classificações regionais licenciadas. Controlo parental depende da TV | Filtros simuláveis. Não prometer bloqueio do aparelho |
| Guia de TV | Experimental por país e operador | Alta | EPG com direito de redistribuição, preço por negociar | XMLTV de teste. Validar mudança de canal em aparelho |
| Subscription Advisor | Parcial. Ofertas por título e preferências. Sem estimativa de poupança | Média | JustWatch via TMDB. Preços e planos exigem fonte autorizada | Comparar conjuntos sintéticos |
| Aprendizagem local | Ordenação por preferências, vistos, favoritos e pedidos recentes | Média | Heurísticas locais. Nano opcional | Testar ordenação, depois utilidade com utilizadores |
| Estreias e episódios novos | Experimental | Média | Calendário licenciado, tarefas periódicas, permissão de notificações | Simular datas, quotas e notificações |
| AI Scene Finder | Parcial. Episódios candidatos por índice e sinopses. Sem minuto exato | Alta | Índice local e TMDB opcional | Casos rotulados, aferir vários idiomas |
| AI Scene Skip | Indisponível via v2 sem informação do botão | Alta | Exige API autorizada do leitor. Sem introspeção da interface nem DRM | Simular decisão. Exige integração real |
| Continue Watching | Parcial. Último título reconhecido, sem posição sincronizada | Alta | Retoma depende do serviço. Histórico real requer autorização | Simular histórico e verificar no leitor |
| Private Listening | Experimental sem caminho universal TV → telefone | Alta | API de áudio do fabricante e direitos de transmissão desconhecidos | Apenas áudio próprio no laboratório. Medir sincronização |
| Espelhamento | Painel Android. Sem recetor próprio | Alta | Autorização do sistema e dispositivo compatível | Confirmar hardware. Conteúdo protegido pode ficar preto |

## Componentes estudados e licenciamento

- [androidtvremote2 0.3.3](https://github.com/tronikos/androidtvremote2) declara Apache-2.0 no `pyproject.toml` consultado. Os testes usam vetores do protocolo. O APK não incorpora o runtime Python.
- [AndroidX](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt), [Kotlin](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) e [OkHttp](https://github.com/square/okhttp/blob/master/LICENSE.txt) e [Home Assistant Core](https://github.com/home-assistant/core/blob/dev/LICENSE.md) disponibilizam código sob Apache-2.0. OkHttp e AndroidX já são utilizados. [Robolectric](https://github.com/robolectric/robolectric/blob/master/LICENSE) é uma dependência de teste, sob MIT com um subconjunto Apache-2.0. [Protobuf](https://github.com/protocolbuffers/protobuf/blob/main/LICENSE) tem licença BSD de três cláusulas. Rever avisos e dependências transitivas por versão antes da distribuição.
- AppWidgetProvider e TileService evitam bibliotecas extra e serviços residentes. [Glance](https://developer.android.com/develop/ui/compose/glance) é a alternativa AndroidX se houver widgets com estado mais complexo.
- Cast, Play Billing, Mobile Ads, UMP e ML Kit usam termos próprios do Google. A licença de um cliente de API não concede direitos sobre imagens, sinopses, logótipos ou marcas. A [análise anterior](verificacao-0.5/RELATORIO.md) documenta as alternativas de IA e os limites das plataformas.

## Próxima validação

1. Instalar por cima da 0.5, com uma conversa, um emparelhamento, um alarme e um fornecedor guardados. Testar num TCL e num segundo aparelho. Confirmar a troca de rede, a troca de IP e a reconexão.
2. Testar com microfone, teclado, recetor Cast, apps de streaming autenticadas, perda de rede, ecrã bloqueado e poupança de bateria. Observar o LED e estado do painel após POWER.
3. Rever traduções com falantes dos sete locais, serviços de acessibilidade, letras ampliadas e tablet. Testar o widget em lançadores de fabricantes diferentes.
4. Priorizar a validação de privacidade, licenças e compras em faixa interna antes de experimentar recorrências, EPG ou notificações. Não contratar fontes antes de conhecer preço e termos.

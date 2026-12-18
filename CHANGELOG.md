# TVAI Beta 0.6.1

Código 9 e mesmo pacote da 0.6. Modelo de intenções incorporado no APK, recomendações offline por estado de espírito e perguntas contextuais, opção de instalar Qwen3 0.6B INT4 por LiteRT-LM, verificação de integridade e remoção. A conversa explícita com Qwen não controla a televisão. [Detalhes e testes](IA-INTERNA.md).

# TVAI Beta 0.6

Atualização de `pt.aitv.assistant`, código 7 para 8, Android 8 ou posterior.

- O ecrã de conversa reúne seis atalhos personalizáveis, seletor de TV e sugestões. O menu lateral apresenta as ferramentas, o histórico pesquisável, as preferências, os modelos e Premium. Ao abrir o menu, os botões por baixo deixam de ser anunciados aos leitores de ecrã.
- O comando adapta os grupos de botões à sessão. Há ecrãs para energia, gestos, atalhos, rotinas, modo cinema, recomendações e procura por cena. Um widget e um mosaico Android abrem controlos específicos.
- O temporizador aceita duração ou hora local. Os alarmes continuam associados à TV escolhida e reutilizam as proteções da Beta 0.5.
- O catálogo permite marcar títulos como vistos. A pesquisa por formulário fica separada do executor. As sugestões usam dados locais, preferências e o catálogo configurado.
- Recursos Android em sete variantes, tema e idioma de ditado configuráveis. A interpretação de comandos reconhece variações em seis línguas. A revisão linguística continua.
- Google Mobile Ads, UMP e Google Play Billing integrados com configuração separada. Apenas publicidade de teste na beta. A oferta Premium de compra única depende da configuração comercial e dos testes na loja.
- Removidos o módulo de instalação na televisão e a ponte antiga. O cofre passou para o módulo móvel. Mantidos os nomes dos dados e a compatibilidade das credenciais anteriores.
- Android SDK alvo 36, testes de comandos, acessibilidade, idioma, navegação e validação de recibos simulados. A [verificação](RELATORIO.md) descreve os limites dos testes e os passos de publicação.

[Histórico da Beta 0.5](verificacao-0.5/CHANGELOG.md)

# TVAI · Onde assistir

**Estado** — Planeado para depois da Beta 0.4. O objetivo é responder a «Em qual dos meus serviços consigo ver este filme sem pagar mais?» e abrir a plataforma escolhida na TV.

## Ponto de partida

A 0.4 já permite escolher o país, atualizar uma seleção da Netflix via TMDB e consultar créditos do TMDB e da JustWatch. A seleção do telemóvel usa um ficheiro local. O servidor opcional já usa SQLite. Falta comparar as ofertas por título entre serviços.

## Critérios de aceitação

- [ ] **TVAI-01 · Disponibilidade por título.** Consultar os dados da JustWatch pela API do TMDB com a credencial existente. Usar `GET /3/movie/{movie_id}/watch/providers` para filmes e `GET /3/tv/{series_id}/watch/providers` para séries. Atualizar diariamente os resultados usados recentemente. Mostrar a data da última consulta e distinguir ausência de dados de falha de ligação.
- [ ] **TVAI-02 · País.** Reutilizar o país selecionado na app e ler apenas o bloco regional correspondente em `results`. Ao mudar de BR para PT, recalcular ofertas e sugestões sem misturar mercados. Nunca inferir disponibilidade de um episódio a partir da série inteira.
- [ ] **TVAI-03 · Subscrições.** Listar serviços do país por identificador do fornecedor. Permitir escolher vários ou nenhum, editar e guardar a seleção no dispositivo. Não solicitar credenciais de streaming. Registar uma preferência não comprova o acesso pelo plano ou perfil.
- [ ] **TVAI-04 · Recomendações.** Ampliar a descoberta para além do filtro fixo da Netflix. A IA local deve interpretar o pedido e priorizar opções incluídas nos serviços assinalados. Respeitar filtros explícitos como «só grátis» ou «apenas Prime Video». Explicar por que cada opção foi sugerida.
- [ ] **TVAI-05 · Tipo de acesso.** Distinguir `flatrate` (subscrição), `free` (gratuito), `ads` (com anúncios), `rent` (aluguer) e `buy` (compra). Preservar múltiplas modalidades no mesmo serviço. Não inventar preços. Um título disponível apenas para aluguer num serviço subscrito nunca conta como incluído.
- [ ] **TVAI-06 · Abrir na TV.** Ao receber um pedido de reprodução, escolher uma oferta elegível e usar o comando por Wi-Fi. Se houver empate relevante, pedir a escolha. Usar uma ligação direta validada quando existir. Caso contrário, abrir a plataforma e pesquisar o título. Distinguir envio, abertura e reprodução confirmada. Nunca autorizar compras ou alugueres automaticamente.
- [ ] **TVAI-07 · SQLite no telemóvel.** Guardar preferências e resultados por país, tipo de obra, ID TMDB e data. Reutilizar a consulta durante 24 horas. Ao editar subscrições, reordenar sem nova chamada. Sem rede, assinalar dados antigos e preservar a última resposta válida. Permitir limpar a memória.
- [ ] **TVAI-08 · Créditos.** Apresentar JustWatch junto das ofertas e manter logótipo, aviso e atribuição do TMDB. Usar a ligação regional fornecida para consultar onde assistir. Essa ligação pode apontar para uma página informativa.

## Testes para concluir

1. Simular o mesmo título com subscrição em Portugal e apenas compra no Brasil. Alternar o país e verificar a atualização da lista e da decisão.
2. Marcar dois serviços. Confirmar que uma oferta incluída tem prioridade sobre aluguer, mesmo que o serviço de aluguer esteja assinalado.
3. Repetir a pesquisa sem rede antes e depois de 24 horas. Conferir chamadas, data e estado dos dados.
4. Testar uma plataforma sem ligação direta e outra sem app instalada. Verificar que o chat não anuncia reprodução sem confirmação.
5. Simular ofertas gratuitas, com anúncios e pagas no mesmo fornecedor, um país sem dados e uma resposta HTTP 429.

## Dependências e licenciamento

Reutilizar o acesso ao TMDB durante o desenvolvimento, sem contratar outra API da JustWatch nesta fase. A utilização não comercial pode ser gratuita conforme os termos aplicáveis. Alojamento e IA externa podem ter custos. Antes de monetizar, confirmar o licenciamento comercial do TMDB, as condições dos dados da JustWatch e os direitos de utilização de imagens e marcas.

[Ofertas de filmes](https://developer.themoviedb.org/reference/movie-watch-providers) · [Ofertas de séries](https://developer.themoviedb.org/reference/tv-series-watch-providers) · [Termos e atribuição](https://developer.themoviedb.org/docs/faq)

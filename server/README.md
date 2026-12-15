# Servidor privado do AI TV Assistant 0.4

O servidor mantém uma seleção diária de filmes e séries da Netflix por país. O proxy da OpenAI é opcional. A app controla a TV na rede local. Esta pasta contém o servidor para alojamento próprio. Não existe um endereço público pré-configurado.

## Preparar o acesso

Use Python 3.12 e Docker Compose v2 numa máquina com um domínio seu e portas 80 e 443 disponíveis. Na pasta `server/`, execute os comandos num terminal privado.

```sh
umask 077
cp example.env .env
python3 device.py
```

O último comando gera um token de 256 bits para um dispositivo e o respetivo hash SHA-256. Transfira o token privado para o telemóvel por um canal seguro. Coloque apenas o hash nas listas de dispositivos do ficheiro `.env`. Gere um token diferente para cada aparelho. Não envie as chaves dos fornecedores para o telemóvel ao usar este servidor.

| Variável em `.env` | Valor |
|---|---|
| `AITV_DOMAIN` | Domínio DNS que aponta para o servidor, sem protocolo nem caminho |
| `TMDB_READ_TOKEN` | [API Read Access Token](https://developer.themoviedb.org/docs/authentication-application) do TMDB. Copie só o valor, sem o prefixo Bearer |
| `AITV_CATALOG_TOKENS` | Hashes autorizados para catálogo, separados por vírgula |
| `AITV_COUNTRIES` | Entre 1 e 12 países em ISO 3166-1 alfa-2. Por omissão, BR,PT,US |
| `AITV_PAGES` | De 1 a 3 páginas de até 20 itens por tipo e país. O valor inicial 1 equivale a até 40 títulos por país |
| `OPENAI_API_KEY` | Chave de projeto da OpenAI, necessária apenas para o proxy |
| `AITV_CHAT_TOKENS` | Hashes autorizados para IA. Deixe vazio para desativar. Um mesmo hash pode ter ambos os acessos |
| `AITV_MODEL` | Único modelo autorizado no proxy. Inicialmente `gpt-4.1-mini` |
| `AITV_CHAT_DAILY` | De 1 a 1000 pedidos por dispositivo e dia UTC. Valor inicial 100 |

Configure pelo menos um acesso. Se preferir apenas a IA, deixe vazios o token TMDB e a lista do catálogo. A conta TMDB, o alojamento, o nome DNS e as credenciais de IA são responsabilidade do operador. As chamadas de IA podem ter custo.

## Iniciar e ligar ao Android

```sh
docker compose config --quiet
docker compose up -d --build
```

O Caddy expõe HTTPS, gere o certificado do domínio e encaminha os pedidos para a API na rede privada do Compose. Mantenha a porta 8000 inacessível pela internet. Não publique a TV, a porta do comando remoto ou a do complemento. Verifique a resposta a `https://seu-dominio/healthz`. O estado `ok` confirma o processo HTTP. Para validar as chaves externas, faça uma atualização na app e teste o fornecedor de IA.

1. Na configuração do catálogo, escolha o país, use como URL base `https://seu-dominio/v1` e cole o token privado do dispositivo.
2. Para usar a IA pelo servidor, selecione **Compatível** nas definições do fornecedor. Indique a mesma URL base, o nome definido em `AITV_MODEL` e um token com acesso de chat. Teste a ligação e guarde.
3. Para revogar um aparelho remova o hash de ambas as listas e recrie o processo com `docker compose up -d --force-recreate api`. Não partilhe `.env`, a saída do gerador nem registos de infraestrutura que possam incluir cabeçalhos. Restrinja a administração do Docker a operadores de confiança.

## Alcance e funcionamento

- `GET /v1/catalog?country=BR` devolve `country`, `updatedAt` em milissegundos UTC e `items`. Usa os filtros de filmes e séries do TMDB para o fornecedor Netflix 8 com subscrição `flatrate`, ordenados por popularidade. A escolha de país considera o mercado do catálogo, sem consultar perfis ou planos individuais. As línguas dos dados são pt-BR, pt-PT e en-US para outros países.
- A seleção contém até 120 títulos por país com a configuração máxima. Cada entrada pode incluir ano, nota TMDB de 0 a 10, duração, géneros, resumo, cartaz e ligação a um trailer no YouTube. Os campos em falta ficam vazios ou a zero. Na TV a duração é por episódio e pode usar o último episódio conhecido. O ficheiro `links.tsv` associa 36 obras conhecidas por tipo, identificador TMDB e ano ao identificador Netflix. O TMDB não fornece ligações de reprodução direta. Outros títulos dependem da pesquisa da app. A disponibilidade e o sucesso da reprodução podem variar.
- No arranque e depois a cada dez minutos, um único processo verifica quais os países sem dados ou com dados há pelo menos 24 horas. Também pode iniciar a atualização ao receber um pedido. Até 42 pedidos TMDB por país e página em cada ciclo, incluindo detalhes. Partilha a tarefa entre utilizadores, permite duas regiões em paralelo, limita os pedidos externos a seis simultâneos e a dez inícios por segundo. A cada nova configuração comece por poucos países. Mantenha apenas um processo e uma réplica com a base SQLite persistente.
- A resposta pode aguardar até 23 segundos. Se uma atualização falhar, o servidor mantém a versão anterior e a data original. O cabeçalho `X-Catalog-State: stale` assinala dados com pelo menos um dia. Sem versão guardada, emite HTTP 503. Após uma tentativa que falhou há um intervalo de três horas, mesmo que o processo reinicie. Para antecipar nova tentativa depois de corrigir uma chave, pare a API, limpe apenas a reserva com o comando abaixo e recrie o serviço. Preserve os restantes dados e quotas.

```sh
docker compose stop api
docker compose run --rm --no-deps api python -c 'from service import Settings,Store; s=Store(Settings.load().path); s.db.execute("DELETE FROM retry"); s.db.commit(); s.close()'
docker compose up -d api
```

- `POST /v1/chat/completions` aceita texto e funções no formato da app. O endereço da OpenAI é fixo. Desativa o armazenamento do resultado pela opção `store=false`, limita o corpo a 128 KiB e a saída a 1200 tokens. Cada dispositivo pode fazer até 30 pedidos de catálogo e 18 de IA por minuto. O total de pedidos de IA tem um teto global de 5000 por dia UTC, além da quota por dispositivo. Um turno de conversa pode consumir vários pedidos. Configure também limites de despesa no fornecedor. Só atribua acesso a quem confiar.
- Ambos os endpoints exigem `Authorization: Bearer <token do dispositivo>`. O servidor guarda a seleção e contadores de utilização por hash em SQLite. Não guarda mensagens ou capturas de ecrã. O fornecedor de IA recebe o conteúdo dos pedidos e pode aplicar as próprias políticas de retenção. Antes de uma oferta comercial recomenda-se proteção contra abuso na infraestrutura, gestão de contas, rotação de chaves, revisão de segurança e validação jurídica do licenciamento.

## Testar localmente

```sh
python3.12 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
python -m unittest -v
python smoke.py
```

Os testes de integração simulam respostas do TMDB e da OpenAI, incluindo falhas. O teste HTTP inicia Uvicorn numa porta livre de localhost, valida o estado e os acessos e encerra o processo. Não exige conta externa. As mensagens de falha de atualização durante os testes são esperadas. A imagem Docker executa os testes unitários ao compilar. Em redes corporativas que utilizem uma autoridade certificadora privada, o Dockerfile aceita o segredo BuildKit opcional `pip_ca` com um pacote de certificados públicos de confiança apenas para a instalação das dependências.

## Dados e termos

This product uses the TMDB API but is not endorsed or certified by TMDB.

A disponibilidade por serviço é fornecida pela JustWatch via TMDB. Consulte a [atribuição e condições comerciais](https://developer.themoviedb.org/docs/faq), a [descoberta de filmes](https://developer.themoviedb.org/reference/discover-movie), a [descoberta de séries](https://developer.themoviedb.org/reference/discover-tv) e os [dados de fornecedores](https://developer.themoviedb.org/reference/movie-watch-providers). Garanta as licenças necessárias antes de comercializar. Este servidor não constitui uma integração oficial da Netflix.

# Testes dos plugins da Mesa

Partidas roteirizadas, sem tela, rodando no motor do XMage instalado. Usam a bancada oficial deles, o `Mage.Tests`.

## Rodar

Na raiz do repositório:

```powershell
servidor-xmage-plugin\testes\testar.cmd
```

Com um texto no fim, roda só os testes com ele no nome: `testar.cmd Gigante`, `testar.cmd veneno`.

O comando compila os plugins e os testes a partir do código atual e mostra uma linha por teste. Código de saída 0 quer dizer que tudo passou. O log das jogadas fica em `saida\log.txt`. Tudo o que é gerado fica em `saida\`, ignorada pelo git; pode apagar quando quiser.

## Jogar o Two-Headed Giant de teste neste PC

```powershell
servidor-xmage-plugin\testes\jogar-teste.cmd
```

Copia o servidor do XMage para `saida\jogo`, em outra porta, liga um servidor de amigos local e abre duas Mesas no navegador, `Teste1` e `Teste2`. Com `jogar-teste.cmd 4`, abre quatro. A primeira vez demora mais e ocupa alguns GB, por causa do banco de cartas de cada uma. Nada fala com o Zera nem muda a Mesa instalada.

1. No `Teste1`: Jogar online, Criar sala, modo **Two-Headed Giant (teste)**. Com 2 bots, bastam as duas Mesas; eles usam o bot que sabe jogar em dupla (`MesaCabecasBot`), só deste modo.
2. No `Teste2`: entrar na sala. De volta ao `Teste1`: começar.

Na janela do comando: `cair 2` derruba a Mesa 2, `voltar 2` abre de novo (clique em *Voltar para a partida*), `sair` fecha tudo. Os decks usados são uma cópia dos seus.

Mudou o código do modo? Rode antes `servidor-xmage-plugin\compilar-cabecas.cmd`: este teste usa o `.jar`.

## O que precisa no PC

1. **JDK 11 ou mais novo** no PATH.
2. **XMage 1.4.63 instalado.** Procura uma pasta `XMage` ao lado do repositório e depois em `Games\Mesa\XMage`, na pasta do usuário. Em outro lugar, diga na variável `MESA_XMAGE`.
3. **Código-fonte do XMage**, uns 56 MB, numa pasta `xmage-1.4.63-fonte` ao lado do repositório ou em alguma pasta acima dele. Em outro lugar, use `MESA_XMAGE_FONTE`. Para baixar, na pasta que guarda o repositório:

```powershell
git clone --depth 1 --filter=blob:none --no-checkout --branch xmage_1.4.63V2 https://github.com/magefree/mage.git xmage-1.4.63-fonte
```
```powershell
git -C xmage-1.4.63-fonte config core.longpaths true
```
```powershell
git -C xmage-1.4.63-fonte sparse-checkout set Mage Mage.Common Mage.Server Mage.Server.Plugins Mage.Tests
```
```powershell
git -C xmage-1.4.63-fonte checkout
```

O XMage instalado e o código-fonte só são lidos.

## O que tem aqui

| Arquivo em `src/` | Para quê |
|---|---|
| `mesa/testes/BancadaTest` | a bancada funciona: uma partida de quatro joga turnos inteiros e acaba |
| `mesa/testes/CamposTest` | os campos privados que os plugins usam por reflexão ainda existem. Rode antes de trocar a versão do XMage |
| `mesa/testes/GiganteHojeTest` | retrato do 2v2 Gigante de hoje, com o código do repositório |
| `mesa/testes/GiganteNoJarTest` | os mesmos testes com o `.jar` do repositório, carregado como o servidor carrega |
| `mesa/testes/BloqueioTest` | bloqueio ilegal com todas as criaturas bloqueando: o jogo pergunta de novo em vez de travar. O defensor é o jogador humano do XMage |
| `mesa/testes/CabecasTurnoTest` | Two-Headed Giant novo, fase 1: o turno do time |
| `mesa/testes/CabecasVidaTest` | Two-Headed Giant novo, fase 2: vida, veneno e fim de jogo |
| `mesa/testes/CabecasGatilhosTest` | Two-Headed Giant novo, fase 3: gatilhos de etapa e prioridade do time |
| `mesa/testes/CabecasCombateTest` | Two-Headed Giant novo, fase 4: o time ataca e defende junto |
| `mesa/testes/CabecasTurnosTest` | Two-Headed Giant novo, fase 5: turno extra, pular, controlar, sair, cair e voltar |
| `mesa/testes/PartidaDeCabecas` | base das cenas do modo novo, no carregador de plugins do servidor |
| `mesa/testes/PartidaDeTimes` | base das partidas A e B contra C e D |
| `mesa/testes/JogadorDeTeste` | o jogador roteirizado, ajustado para times. `escolheTodos` escolhe todos ao proliferar |
| `org/junit/` | substituto mínimo do JUnit 4, que não vem com o XMage |

Os testes `difereDaRegra_...` registram o que o 2v2 Gigante faz **diferente** da regra oficial. Se um deles falhar depois de uma melhoria de propósito, atualize o teste. O PR #37 muda o `ateOFimDoTurnoAcabaAntesDoAtaque`.

Passou no `GiganteHojeTest` e falhou no `GiganteNoJarTest`? Provavelmente o `.jar` não foi recompilado.

## Escrever um teste

Crie uma classe com nome terminado em `Test` em `src/mesa/testes`. `GiganteHojeTest` é um bom modelo; as cenas do XMage em `Mage.Tests/src/test/java/org/mage/test` mostram o resto.

- A bancada senta cada jogador criado **antes** do anterior. Crie de trás para a frente para a ordem ficar A, B, C, D.
- Em modo de teste ninguém recebe mão inicial: a mão é só o que `addCard` põe, mais as compras.
- Terreno e feitiço precisam da pilha vazia. Se o parceiro acabou de conjurar, use `waitStackResolved` antes.
- Roteiro que sobra sem usar derruba o teste. Criatura obrigada a atacar pede o alvo com `addTarget`, não com `attack`.
- Código novo que escreva na vida por reflexão deve usar `jogador.getRealPlayer()`: o jogador de teste é uma casca em volta do verdadeiro.

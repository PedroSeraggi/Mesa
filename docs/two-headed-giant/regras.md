# Two-Headed Giant: guia de regras

Guia de consulta com as nossas palavras. Na dúvida, vale o texto oficial.

| | |
|---|---|
| Fonte | [Comprehensive Rules, TXT](https://media.wizards.com/2026/downloads/MagicCompRules%2020261106.txt), da [página de regras](https://magic.wizards.com/en/rules) |
| Vigência | **6 de novembro de 2026** |
| Cópia local | `docs/two-headed-giant/oficial/MagicCompRules-20261106.txt`, ignorada pelo git |
| SHA-256 | `524f5195a1e5f54bb13c735edf399ac717a4458e2713f398d1a3e6877186b829` |
| Formato | [página do Two-Headed Giant](https://magic.wizards.com/en/formats/two-headed-giant), sem data, lida em 18/12/2026 |

Para baixar de novo, na raiz do repositório:

```powershell
curl.exe -fL --create-dirs -o docs/two-headed-giant/oficial/MagicCompRules-20261106.txt "https://media.wizards.com/2026/downloads/MagicCompRules%2020261106.txt"
```

Quando sair versão nova, confira 805 e 810 de novo: os números mudam entre edições.

## O essencial

- Dois times de dois, um turno por time, vida e veneno do time. Mão, mana, grimório, terrenos e permanentes continuam de cada um.
- Os dois jogam na mesma fase, e cada um compra e pode baixar o seu terreno.
- Um ataque só e um bloqueio só, do time.
- Perdeu um, perdeu o time.

## Times e início

| Regra | O que diz |
|---|---|
| 102.3 | Parceiro é quem está no seu time; oponente é quem não está. |
| 102.4 | "Seu time" numa carta quer dizer você e/ou seus parceiros. |
| 805.1, 810.2 | O 2HG sempre usa o turno compartilhado, com o time sentado lado a lado. |
| 805.2 | Cada time tem um **jogador principal**, o da direita na visão do time. Se não houver acordo, ele decide. |
| 805.3, 103.1a | Sorteia-se o **time** que começa. |
| 103.5d, 805.3a | Mulligan: o time inicial declara, depois o outro; então todos fazem juntos. Cada um decide por si e pode fazer mesmo que o parceiro tenha ficado com a mão. |
| 103.5c | Em multijogador, o primeiro mulligan não conta. |
| 103.6c, 805.3b | Cartas que começam em jogo: o time inicial primeiro. |
| 103.8b, 800.7, 810.6 | O time que começa **pula a compra do primeiro turno**. |

## Vida e veneno

| Regra | O que diz |
|---|---|
| 103.4a, 119.1a, 810.4 | O time começa com **30**. Em Commander são 60, ver abaixo. |
| 810.9 | Dano, perda e ganho acontecem com **cada jogador**; o resultado vai para o total do time. 4 de dano em cada jogador tira 8 de cada time. |
| 810.9a | Quem pergunta a vida de um jogador recebe a do time. |
| 119.4a, 810.9b | Os dois pagando juntos não podem passar do total do time. |
| 810.9c | "A vida vira N": o jogador ganha ou perde a diferença a partir do total do time. |
| 810.9d | Se vale para os dois, o time escolhe um e só ele é afetado. |
| 810.9e | Não se troca vida com o parceiro. |
| 810.9f | Ao redistribuir totais, no máximo um jogador de cada time. |
| 810.9g, h | "Não pode ganhar" ou "não pode perder vida" vale para o time. Sem poder perder, só se paga 0. |
| 810.10, 810.10a | O veneno é recebido por um jogador, mas o time soma e responde por ele. |
| 810.10b, c, d | Perder veneno, não poder receber e estar "envenenado" valem para o time. |
| 701.34b | Ao proliferar, só um jogador de cada time ganha o marcador de veneno. |

## Vencer e perder

| Regra | O que diz |
|---|---|
| 704.6a, 810.8c | Vida do time em 0 ou menos: o time perde. |
| 704.6b, 810.8d | **15** de veneno: o time perde. A regra dos 10 (704.5c) não vale aqui. |
| 810.8a | Ganhar e perder é sempre do time. "Não pode perder" ou "não pode ganhar" de um vale para os dois. |
| 810.8b | Se um desiste, o time sai e perde na hora. |
| 104.4d | Se os times restantes perdem juntos, empata. |
| 810.11 | Com mais gente por time: mais 15 de vida e mais 5 de veneno por jogador além do segundo. |

## O turno do time

| Regra | O que diz |
|---|---|
| 805.4a | Time ativo é o dono do turno; o outro é o não ativo. |
| 805.4b | Cada um compra na etapa de compra. |
| 805.4c | Cada um pode baixar um terreno por turno do time. |
| 805.4d | No começo de etapa ou fase: gatilhos de "cada jogador" ou "cada oponente" saem uma vez **por jogador** só se o texto fala "aquele jogador" ou parecido. Se não fala, saem uma vez. |
| 805.6, 805.6a | Escolhas ao mesmo tempo: o time ativo primeiro, na ordem que quiser; depois o outro. Compras seguem a mesma ordem. |
| 805.8 | Turno, fase ou etapa extra de um é do time. Pular também. Se um só efeito dá a mesma coisa aos dois, conta **uma vez**. Controlar um jogador é controlar o time. |
| 805.9 | "O jogador ativo" é **um** deles; quem controla a habilidade escolhe na hora de aplicar. |
| 502.2a, 732.2a, b | Dia e noite: vira noite se ninguém do time anterior conjurou; vira dia se **algum** jogador dele conjurou duas ou mais. |

Consequência que surpreende: com Necropotence ("pule sua etapa de compra"), o time inteiro fica sem a etapa. É a nossa leitura da 805.8.

## Prioridade e pilha

| Regra | O que diz |
|---|---|
| 117.6, 805.5 | Quem tem prioridade é o time. |
| 805.5a | Qualquer um dos dois age enquanto o time tem prioridade. |
| 805.5b | O time passa quando ninguém nele quer agir. Todos os times passando seguidos, resolve o topo ou acaba a etapa; depois a prioridade volta ao time ativo. |
| 805.7 | Gatilhos: o time ativo põe os dos dois jogadores na ordem que quiser; depois o outro time. |

## Combate

| Regra | O que diz |
|---|---|
| 506.2b, 805.10a, 810.7 | Time ativo ataca, time não ativo defende. |
| 805.10b | Um ataque combinado, legal como conjunto. Para cada criatura, anuncia-se qual jogador, planeswalker ou batalha ela ataca. |
| 805.10c | "Jogador atacante" é um só: em geral o controlador da criatura bloqueada. |
| 805.10d | Os dois defensores podem bloquear qualquer atacante que ataque o time, seus planeswalkers ou suas batalhas. Também é um conjunto só. |
| 805.10e | "Jogador defensor" é um só: o que aquela criatura atacou. |
| 805.10f | O time ativo anuncia o dano dos atacantes; depois o outro, o dos bloqueadores. |

## Informação

Parceiros podem ver a mão um do outro e combinar jogadas a qualquer momento, mas não mexem nas cartas do outro (810.5).

## Commander

As Comprehensive Rules não têm uma seção de Commander em 2HG: 903 fala de jogadores, 810 de times.

| Assunto | Fonte | Valor |
|---|---|---|
| Vida inicial | [página do formato](https://magic.wizards.com/en/formats/two-headed-giant) e [evento da WPN](https://wpn.wizards.com/en/event/two-headed-giant-commander-night-marvels-spider-man) | **60** por time |
| Decks | página do formato | cada um leva o seu deck, legal em Commander |
| Veneno | página do formato e 810.8d | 15 por time |
| Dano de comandante | 903.10a | um **jogador** que recebeu 21 de um mesmo comandante perde, e o time cai junto |
| Dano de comandante | página do formato | escreve que o **time** perde ao receber 21 de um mesmo comandante |

Os dois últimos podem divergir: 11 num parceiro e 10 no outro derrotam o time se a soma valer. As Comprehensive Rules são o documento de maior autoridade e contam por jogador, que é o que o XMage faz. **Decidido em 18/12/2026: por jogador.**

## Cartas e habilidades que citam time

- **Surge** (702.117): vale se você **ou um parceiro** já conjurou outra mágica no turno. O XMage conta quem não é oponente, então funciona quando o turno for o mesmo.
- **Planechase em 2HG** (901.12): regras próprias; fora do plano.
- **Arquinimigo** (904) também usa turno compartilhado para o time dos heróis. O nosso Arquinimigo não usa; o trabalho daqui poderia servir a ele depois.

## Regra oficial x 2v2 Gigante de hoje

| Assunto | Oficial | 2v2 Gigante | Igual? |
|---|---|---|---|
| Vida inicial | 60 em Commander, 30 fora | 60 | sim, em Commander |
| Turno | um por time | um por jogador: A1, A2, B1, B2 | **não** |
| Ataque | os dois, em todo turno do time | os dois, só no turno do 2º | **não** |
| Enjoo | criatura ataca a partir do próximo turno do time | igual na prática, mas com a janela do turno do parceiro no meio | quase |
| Mágica de feitiço do parceiro | no turno do time, os dois | só no próprio turno | **não** |
| "Até o fim do turno" | dura o turno do time | acaba no turno do 1º; o PR #37 corrige | **não** |
| "Seu turno", "no seu próximo turno" | o turno do time | o de cada um | **não** |
| Primeira compra | o time que começa não compra | todos compram | **não** |
| Turno extra ou pulado | do time | do jogador | **não** |
| Prioridade | do time | de cada jogador, na ordem | **não**, pouco visível |
| Gatilhos ao mesmo tempo | o time ordena os dois | cada um ordena os seus | **não**, pouco visível |
| Total de vida | do time, na hora | do time, na checagem seguinte | quase |
| "Não pode ganhar/perder vida", "não pode perder o jogo" | vale para o time | vale para o jogador | **não** |
| Veneno | 15, somado | 15, somado | sim |
| Proliferar veneno | um por time | pode contar nos dois | **não** |
| Dano de comandante | 21 num jogador | 21 num jogador | sim |
| Parceiro não é oponente | sim | sim | sim |
| Bloquear pelo parceiro | sim | sim | sim |
| Um perde, o time perde | sim | sim | sim |
| Desistir ou cair | o time perde | o parceiro continua sozinho | **não**, de propósito |
| Mulligan | por time, um de graça | mesma ordem; quantos são de graça depende da mesa | sim |
| Ver a mão do parceiro | sim | sim | sim |

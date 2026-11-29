# tarefa;tipo;esforco;duracao;desagrado  (duracao: 1<=5min 2<=15 3<=30 4<=60 5>60)
G="""lavar a louça do jantar;cozinha;2;3;3
tirar o lixo;limpeza;1;1;3
varrer a sala;limpeza;2;2;2
passar pano na casa toda;limpeza;3;4;3
limpar o banheiro;limpeza;3;3;5
lavar o quintal;limpeza;4;4;3
aspirar o sofá;limpeza;2;2;2
limpar os vidros das janelas;limpeza;3;4;3
faxina completa no apartamento;limpeza;5;5;4
limpar a geladeira por dentro;cozinha;3;4;4
fazer o almoço de domingo;cozinha;3;5;2
fazer café;cozinha;1;2;1
preparar marmitas da semana;cozinha;3;5;2
descongelar a carne;cozinha;1;1;1
limpar o fogão;cozinha;3;3;4
guardar a louça;cozinha;1;2;2
colocar roupa na máquina;lavanderia;1;1;1
estender a roupa no varal;lavanderia;2;2;2
passar as camisas;lavanderia;3;4;4
dobrar e guardar as roupas;lavanderia;2;3;2
lavar os tênis na mão;lavanderia;3;3;3
trocar a roupa de cama;lavanderia;2;2;2
fazer as compras do mês no mercado;compras;3;5;3
comprar pão;compras;1;2;1
comprar ração na loja;compras;2;3;1
passar na farmácia e comprar remédio;compras;1;3;2
comprar presente de aniversário da mãe;compras;2;4;2
arrumar a cama;organização;1;1;1
organizar o guarda-roupa;organização;3;5;3
arrumar a despensa;organização;3;4;2
separar roupas para doação;organização;2;4;2
organizar a mesa do escritório;organização;2;3;2
trocar a lâmpada do quarto;manutenção;2;2;2
consertar a torneira pingando;manutenção;3;4;3
pintar a parede da sala;manutenção;5;5;3
desentupir o ralo do banheiro;manutenção;3;3;5
montar a estante nova;manutenção;4;5;3
trocar o botijão de gás;manutenção;3;2;3
calibrar os pneus do carro;manutenção;1;2;2
passear com o cachorro;animais e plantas;2;3;1
dar banho no cachorro;animais e plantas;4;4;3
limpar a caixa de areia do gato;animais e plantas;1;2;5
regar as plantas;animais e plantas;1;2;1
levar o gato ao veterinário;animais e plantas;3;5;3
colocar comida para os gatos;animais e plantas;1;1;1
buscar as crianças na escola;família;2;3;1
ajudar o filho com a lição de casa;família;3;4;2
ligar para a avó;família;1;2;1
planejar o jantar de aniversário de namoro;família;2;4;1
pagar a conta de luz;finanças e burocracia;1;1;2
declarar o imposto de renda;finanças e burocracia;4;5;5
renovar a carteira de motorista;finanças e burocracia;3;5;4
fazer a planilha de gastos do mês;finanças e burocracia;3;4;3
marcar consulta no dentista;saúde;1;2;2
ir à academia;saúde;4;4;3
tomar o remédio da noite;saúde;1;1;1
fazer exame de sangue;saúde;2;4;4
estudar inglês por 1 hora;estudo e trabalho;3;4;2
terminar o relatório do trabalho;estudo e trabalho;4;5;3
ler 20 páginas do livro;estudo e trabalho;2;3;1"""
G=[(a,b,int(c),int(d),int(e)) for a,b,c,d,e in (l.split(';') for l in G.splitlines())]
DEV=[g for i,g in enumerate(G) if i%3==0]; HOLD=[g for i,g in enumerate(G) if i%3]
TIPOS=['limpeza','cozinha','lavanderia','compras','organização','manutenção','animais e plantas','família','finanças e burocracia','saúde','estudo e trabalho','outros']
COD={'limpeza':'limpeza','cozinha':'cozinha','lavanderia':'lavanderia','compras':'compras','organização':'organizacao','manutenção':'manutencao','animais e plantas':'animais','família':'familia','finanças e burocracia':'financas','saúde':'saude','estudo e trabalho':'estudo','outros':'outros'}
G=[(a,COD[b],c,d,e) for a,b,c,d,e in G]; DEV=[g for i,g in enumerate(G) if i%3==0]; HOLD=[g for i,g in enumerate(G) if i%3]; TIPOS=list(COD.values())

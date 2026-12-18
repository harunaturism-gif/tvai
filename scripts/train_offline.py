"""Rebuild the small offline intent model. Python 3, scikit-learn 1.8.0, numpy."""
from pathlib import Path
import re
import struct
import unicodedata
import numpy as np
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.svm import LinearSVC

# Original, public training examples only. Never read conversation history.
examples = {
    "comedy": """preciso de rir|quero rir muito|morrer de rir|dar umas risadas|dar boas gargalhadas|algo leve e divertido|estou triste quero me animar|engraçado para descontrair|comédia divertida|que me faça sorrir|bem humorado|me faz rir|rir até chorar|cheer me up|make me laugh|funny and light|something hilarious|a good laugh|necesito reírme|para reír a carcajadas|algo gracioso|quiero una comedia|pour rigoler|envie de rire|fais moi rire|une comédie amusante|etwas zum lachen|mach mich fröhlich|lustige komödie|хочу посмеяться|хочу комедию|что нибудь смешное|развесели меня""",
    "horror": """quero levar um susto|de ficar com medo|apavorante|terror assustador|de arrepiar|arrepios na espinha|pra perder o sono de medo|fantasmas e assombrações|algo assustador|que me assuste|make me scream|give me nightmares|something scary|scare me|horror movie|quiero pasar miedo|algo de terror|que me asuste|pour avoir peur|fais moi peur|film horreur|gruselig|etwas zum gruseln|horrorfilm|страшное кино|хочу испугаться|фильм ужасов""",
    "action": """muita adrenalina|tiros e perseguições|explosões e pancadaria|lutas e ação|um filme eletrizante|filme de acao|missões de alto risco|corridas e velocidade|tiroteios|something action packed|chases and fights|a lot of action|adrenaline rush|acción y peleas|persecuciones|mucha adrenalina|beaucoup d'action|courses poursuites|plein de combats|viel action|verfolgungsjagden|много экшена|хочу боевик|драки и погони""",
    "romance": """pra ver com meu amor|a dois com a namorada|a dois com namorado|noite romântica|algo apaixonante|história de amor|com o meu par|romance para casal|casal apaixonado|clima de romance|date night|romantic love story|falling in love|para ver en pareja|noche romántica|historia de amor|soirée en amoureux|histoire romantique|histoire d'amour|romantischer abend|liebesgeschichte|про любовь|романтический вечер|мелодрама""",
    "family": """pra ver com os miúdos|adequado às crianças|para a família toda|com meus filhos|mãe e filhos|com a criançada|infantil|para os pequenos|filme em família|filme de família|filha pequena|with my kids|for the whole family|family friendly|for children|para ver con los niños|en familia|para los pequeños|avec les enfants|en famille|mit den kindern|ganze familie|для всей семьи|для детей|с детьми""",
    "mystery": """mistério para desvendar|um enigma|um quebra cabeças|descobrir quem matou|investigação policial|detetives e pistas|resolver um crime|assassinato misterioso|que me faça pensar|surpreender com reviravoltas|solve a murder|whodunit|detective mystery|plot twists|resolver un misterio|investigación de detectives|quién es el asesino|mystère à résoudre|enquête policière|rätsel lösen|detektivgeschichte|детектив|расследование убийства|загадка""",
    "sci": """viagem no tempo|viajar no espaço|ficção científica|outros planetas|mundo futurista|futuro distópico|seres de outro mundo|aliens e robôs|sci fi|science fiction|space adventure|time travel|alien invasion|ciencia ficción|viajes en el tiempo|viajes al espacio|voyage spatial|voyage dans le temps|weltall|zeitreisen|фантастика|космос|путешествия во времени""",
    "thriller": """em suspense até ao fim|uma história tensa|que me prenda ao ecrã|suspense psicológico|não desgrudar da tela|roer as unhas|na ponta do sofá|algo cheio de tensão|edge of my seat|tense thriller|nail biting|suspense y tensión|intriga hasta el final|suspense haletant|tenir en haleine|spannender thriller|nervenkitzel|триллер|держит в напряжении""",
    "plot": """qual é a história|de que se trata|do que se trata|conta mais sobre esse|me conta a história|qual a sinopse|isso fala do quê|fala mais sobre ele|explica sem spoilers|conta um pouco mais|sobre o que é|quanto tempo dura|qual a duração|what is it about|tell me more|how long is it|what is the plot|de qué trata|dime más|cuánto dura|ça raconte quoi|de quoi ça parle|quelle durée|worum geht es|erzähl mir mehr|wie lang|о чем фильм|расскажи подробнее|сколько длится""",
    "another": """outra opção por favor|não curti essa sugestão|tem algo diferente|já conheço esse|tem mais algum|troca a sugestão|passa para outra opção|esse não me convenceu|não gostei desse|mais uma sugestão|other suggestions|another one|anything else|not my style|otra opción|no me convence|otra sugerencia|autre chose|une autre proposition|was anderes|anderer vorschlag|другой вариант|что еще|не понравилось""",
    "other": """olá bom dia|tudo bem|o que sabes fazer|você é inteligente|que dia é hoje|como estás|não quero nada|não mostrar|amanhã|o tempo lá fora|ligar a tv|desligar daqui a uma hora|sem som|descer o volume|mais alto|aumentar o volume|pular introdução|pausa|abre a netflix|coloca trailer park boys|estou com sono|escreve|isto não funciona|ola|bom trabalho|good morning|how are you|volume down|mute the tv|hello|turn it off|play now|skip intro|hola|cómo estás|bonne journée|salut|hallo|guten tag|привет|выключи телевизор"""
}
prefixes = ["", "quero ver ", "indica um filme ", "uma série ", "procuro algo ", "me recomenda ", "algo para ", "I want ", "show me ", "busco ", "je veux ", "ich suche ", "хочу "]

def grams(s):
    folded = "".join(c for c in unicodedata.normalize("NFD", s.lower()) if unicodedata.category(c) != "Mn")
    for word in re.findall("[a-zа-я0-9]+", folded):
        w = "_" + word + "_"
        for n in range(3, 6):
            for i in range(len(w)-n+1):
                yield w[i:i+n]

pairs = [(prefix+phrase, category) for category, group in examples.items()
         for phrase in group.split("|") for prefix in prefixes]
vector = TfidfVectorizer(analyzer=grams, binary=True, dtype=np.float64)
X = vector.fit_transform([row[0] for row in pairs])
svm = LinearSVC(C=1.5, dual=False, random_state=17).fit(X, [row[1] for row in pairs])
path = Path(__file__).resolve().parents[1] / "app/src/main/resources/offline.bin"
with path.open("wb") as stream:
    def write(fmt,*args):
        stream.write(struct.pack(">"+fmt,*args))
    def string(value):
        data=value.encode("utf8")
        write("H",len(data))
        stream.write(data)
    write("iii", 0x54564131, len(svm.classes_), X.shape[1])
    for name,bias in zip(svm.classes_,svm.intercept_):
        string(name)
        write("f",bias)
    for i,gram in enumerate(vector.get_feature_names_out()):
        string(gram)
        write("f",vector.idf_[i])
        stream.write(svm.coef_[:,i].astype(">f4").tobytes())
print(len(pairs), "training rows", X.shape[1], "features", path.stat().st_size, "bytes")
if __name__=="__main__":
    import sys
    for value in sys.argv[1:]:
        scores=svm.decision_function(vector.transform([value]))[0]
        print(value, [(svm.classes_[i].item(), round(float(scores[i]),2)) for i in scores.argsort()[-2:]])

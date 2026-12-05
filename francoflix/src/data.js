// Catálogo de FrancoFlix.
// Los videos son películas abiertas (Blender Foundation, licencia Creative Commons)
// y clips de muestra públicos alojados por Google. Los títulos "Originales FrancoFlix"
// son ficticios y usan esos clips como tráiler.
const V = 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/'

export const titles = [
  {
    id: 'sintel', title: 'Sintel', year: 2010, age: '13+', duration: '15 min', match: 98,
    genres: ['Fantasía', 'Aventura', 'Animación'], colors: ['#3a1c71', '#d76d77'],
    description: 'Una joven guerrera recorre tierras heladas y peligrosas en busca del pequeño dragón que una vez rescató. Lo que encuentra al final del viaje la cambiará para siempre.',
    video: V + 'Sintel.mp4', featured: true,
  },
  {
    id: 'bbb', title: 'Big Buck Bunny', year: 2008, age: 'ATP', duration: '10 min', match: 95,
    genres: ['Comedia', 'Animación', 'Familia'], colors: ['#56ab2f', '#a8e063'],
    description: 'Un conejo gigante y bonachón decide que ya fue suficiente: tres roedores traviesos están a punto de descubrir lo que pasa cuando se colma su paciencia.',
    video: V + 'BigBuckBunny.mp4', featured: true,
  },
  {
    id: 'tos', title: 'Tears of Steel', year: 2012, age: '13+', duration: '12 min', match: 93,
    genres: ['Ciencia ficción', 'Acción'], colors: ['#141e30', '#4ca1af'],
    description: 'En una Ámsterdam futurista, un grupo de científicos intenta salvar al mundo de unos robots destructivos reviviendo un viejo recuerdo de amor.',
    video: V + 'TearsOfSteel.mp4', featured: true,
  },
  {
    id: 'ed', title: 'Elephants Dream', year: 2006, age: '13+', duration: '11 min', match: 88,
    genres: ['Ciencia ficción', 'Misterio', 'Animación'], colors: ['#232526', '#ff8c00'],
    description: 'Dos personajes atrapados en una máquina infinita y surrealista: uno cree que la entiende, el otro sólo quiere escapar.',
    video: V + 'ElephantsDream.mp4',
  },
  {
    id: 'llama', title: 'La Llama Eterna', year: 2025, age: '16+', duration: '1 temporada', match: 97, original: true,
    genres: ['Drama', 'Acción'], colors: ['#f12711', '#f5af19'],
    description: 'Un bombero retirado vuelve al servicio cuando una serie de incendios misteriosos amenaza a su ciudad natal.',
    video: V + 'ForBiggerBlazes.mp4',
  },
  {
    id: 'fuga', title: 'Rutas de Escape', year: 2024, age: '16+', duration: '2 temporadas', match: 91, original: true,
    genres: ['Thriller', 'Suspenso'], colors: ['#0f2027', '#2c5364'],
    description: 'Cinco desconocidos despiertan en un tren que no se detiene. Cada estación revela un secreto que ninguno quería contar.',
    video: V + 'ForBiggerEscapes.mp4',
  },
  {
    id: 'fiesta', title: 'Noche de Juegos', year: 2023, age: '13+', duration: '1 h 34 min', match: 86, original: true,
    genres: ['Comedia'], colors: ['#ee0979', '#ff6a00'],
    description: 'Lo que empezó como una tranquila noche de juegos de mesa entre amigos termina en la persecución más absurda del año.',
    video: V + 'ForBiggerFun.mp4',
  },
  {
    id: 'ruta', title: 'Kilómetro Cero', year: 2025, age: '13+', duration: '1 h 48 min', match: 90, original: true,
    genres: ['Aventura', 'Drama'], colors: ['#1d976c', '#93f9b9'],
    description: 'Dos hermanos cruzan el continente en un auto viejo para cumplir la última promesa que le hicieron a su padre.',
    video: V + 'ForBiggerJoyrides.mp4',
  },
  {
    id: 'meltdown', title: 'Punto de Quiebre', year: 2024, age: '18+', duration: '1 temporada', match: 89, original: true,
    genres: ['Thriller', 'Drama'], colors: ['#42275a', '#734b6d'],
    description: 'Una analista financiera descubre un fraude millonario y tiene 48 horas para decidir de qué lado está.',
    video: V + 'ForBiggerMeltdowns.mp4',
  },
  {
    id: 'barro', title: 'Barro y Asfalto', year: 2022, age: 'ATP', duration: '45 min', match: 82,
    genres: ['Documental', 'Motor'], colors: ['#614385', '#516395'],
    description: 'Un viaje por caminos de tierra y ruta para poner a prueba hasta dónde puede llegar un auto familiar.',
    video: V + 'SubaruOutbackOnStreetAndDirt.mp4',
  },
  {
    id: 'gti', title: 'Prueba de Manejo', year: 2021, age: 'ATP', duration: '40 min', match: 79,
    genres: ['Documental', 'Motor'], colors: ['#000428', '#004e92'],
    description: 'Análisis a fondo, sin vueltas, de uno de los compactos deportivos más queridos.',
    video: V + 'VolkswagenGTIReview.mp4',
  },
  {
    id: 'bullrun', title: 'La Gran Carrera', year: 2023, age: '13+', duration: '1 temporada', match: 92, original: true,
    genres: ['Reality', 'Motor', 'Aventura'], colors: ['#c31432', '#240b36'],
    description: 'Pilotos aficionados, autos increíbles y miles de kilómetros por delante. Sólo uno cruzará primero la meta.',
    video: V + 'WeAreGoingOnBullrun.mp4',
  },
  {
    id: 'grand', title: 'Con Mil Alcanza', year: 2022, age: 'ATP', duration: '38 min', match: 84,
    genres: ['Documental', 'Comedia'], colors: ['#e65c00', '#f9d423'],
    description: '¿Qué auto se puede conseguir con muy poca plata? Un experimento tan divertido como revelador.',
    video: V + 'WhatCarCanYouGetForAGrand.mp4',
  },
]

const byGenre = (g) => titles.filter((t) => t.genres.includes(g))

export const rows = [
  { id: 'trending', title: 'Tendencias ahora', items: ['sintel', 'llama', 'bbb', 'fuga', 'tos', 'bullrun', 'ruta'] },
  { id: 'originals', title: 'Originales FrancoFlix', items: titles.filter((t) => t.original).map((t) => t.id), large: true },
  { id: 'anim', title: 'Animación', items: byGenre('Animación').map((t) => t.id) },
  { id: 'scifi', title: 'Ciencia ficción y fantasía', items: ['tos', 'ed', 'sintel', 'fuga'] },
  { id: 'thrill', title: 'Thrillers que no podés dejar de ver', items: ['fuga', 'meltdown', 'llama', 'tos'] },
  { id: 'motor', title: 'Pasión por los motores', items: byGenre('Motor').map((t) => t.id) },
  { id: 'comedy', title: 'Para reírse un rato', items: ['fiesta', 'bbb', 'grand'] },
]

export const profiles = [
  { id: 'franco', name: 'Franco', color: '#e50914' },
  { id: 'familia', name: 'Familia', color: '#2b7de9' },
  { id: 'invitado', name: 'Invitado', color: '#f5a623' },
  { id: 'kids', name: 'Niños', color: '#1db954', kids: true },
]

export const getTitle = (id) => titles.find((t) => t.id === id)

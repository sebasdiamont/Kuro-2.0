import React, { useState, useEffect, useRef } from 'react';
import { 
  BookOpen, Globe, Sparkles, Download, Library as LibraryIcon, Search, 
  Settings, Play, Pause, ChevronLeft, ChevronRight, Maximize2, Minimize2, 
  Languages, Image as ImageIcon, CheckSquare, Square, RefreshCw, Trash2, 
  ExternalLink, FileText, Bookmark, ArrowRight, ShieldCheck, Zap, 
  Sliders, Eye, EyeOff, Layers, Check, Plus, AlertCircle, HardDrive
} from 'lucide-react';

// Types
type TabType = 'library' | 'browser' | 'manual_select' | 'ai_generator' | 'downloads';

interface MangaItem {
  id: string;
  title: string;
  cover: string;
  chaptersCount: number;
  lastReadChapter: string;
  isFavorite: boolean;
  tags: string[];
}

interface DownloadedItem {
  id: string;
  title: string;
  type: 'manga' | 'book' | 'image_batch' | 'ai_art';
  date: string;
  size: string;
  chapters: number;
  thumbnail: string;
}

interface ImageCandidate {
  id: string;
  url: string;
  originalUrl: string;
  width: number;
  height: number;
  qualityScore: number;
  isDuplicate: boolean;
  selected: boolean;
  hash: string;
}

export default function App() {
  const [activeTab, setActiveTab] = useState<TabType>('library');
  const [darkMode, setDarkMode] = useState<boolean>(true);
  const [searchQuery, setSearchQuery] = useState<string>('');

  // Sample Library Data
  const [libraryItems, setLibraryItems] = useState<MangaItem[]>([
    {
      id: '1',
      title: 'Solo Leveling: Ragnarok',
      cover: 'https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=600&auto=format&fit=crop&q=80',
      chaptersCount: 142,
      lastReadChapter: 'Capítulo 89',
      isFavorite: true,
      tags: ['Action', 'Fantasy', 'Webtoon']
    },
    {
      id: '2',
      title: 'Omniscient Reader Aftermath',
      cover: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=600&auto=format&fit=crop&q=80',
      chaptersCount: 210,
      lastReadChapter: 'Capítulo 150',
      isFavorite: true,
      tags: ['Apocalypse', 'Drama', 'Manhwa']
    },
    {
      id: '3',
      title: 'The Beginning After The End',
      cover: 'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=600&auto=format&fit=crop&q=80',
      chaptersCount: 185,
      lastReadChapter: 'Capítulo 175',
      isFavorite: false,
      tags: ['Magic', 'Adventure', 'Isekai']
    }
  ]);

  // Downloads List
  const [downloads, setDownloads] = useState<DownloadedItem[]>([
    {
      id: 'd1',
      title: 'Solo Leveling - Cap 88-90 (Original HD)',
      type: 'manga',
      date: 'Hace 2 horas',
      size: '142 MB',
      chapters: 3,
      thumbnail: 'https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=200&auto=format&fit=crop&q=80'
    },
    {
      id: 'd2',
      title: 'Selección Manual Páginas HD (30 imgs)',
      type: 'image_batch',
      date: 'Ayer',
      size: '88 MB',
      chapters: 1,
      thumbnail: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=200&auto=format&fit=crop&q=80'
    }
  ]);

  // Reader State
  const [isReading, setIsReading] = useState<boolean>(false);
  const [currentMangaTitle, setCurrentMangaTitle] = useState<string>('Solo Leveling: Ragnarok - Capítulo 89');
  const [readerFullscreen, setReaderFullscreen] = useState<boolean>(false);
  const [showReaderControls, setShowReaderControls] = useState<boolean>(true);
  const [readingMode, setReadingMode] = useState<'cascade' | 'single' | 'double'>('cascade');
  const [currentPage, setCurrentPage] = useState<number>(1);
  const totalPages = 24;

  // Translation Overlay State
  const [isTranslating, setIsTranslating] = useState<boolean>(false);
  const [sourceLang, setSourceLang] = useState<string>('auto');
  const [targetLang, setTargetLang] = useState<string>('es');
  const [currentChapterNum, setCurrentChapterNum] = useState<number>(1);

  // Browser & Webtoon Detector State
  const [browserUrl, setBrowserUrl] = useState<string>('https://visortesting.manga/solo-leveling-ragnarok/ch-89');
  const [isScanning, setIsScanning] = useState<boolean>(false);
  const [detectedImages, setDetectedImages] = useState<ImageCandidate[]>([
    { id: 'img-1', url: 'https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=800&auto=format&fit=crop&q=80', originalUrl: 'https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=2400&auto=format&fit=crop&q=100', width: 1200, height: 1800, qualityScore: 98, isDuplicate: false, selected: true, hash: 'a8f9c2' },
    { id: 'img-2', url: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=800&auto=format&fit=crop&q=80', originalUrl: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=2400&auto=format&fit=crop&q=100', width: 1200, height: 1900, qualityScore: 95, isDuplicate: false, selected: true, hash: 'b7e2a1' },
    { id: 'img-3', url: 'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=800&auto=format&fit=crop&q=80', originalUrl: 'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=2400&auto=format&fit=crop&q=100', width: 1200, height: 1750, qualityScore: 92, isDuplicate: false, selected: true, hash: 'c3d4e5' },
    { id: 'img-4', url: 'https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=800&auto=format&fit=crop&q=80', originalUrl: 'https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=2400&auto=format&fit=crop&q=100', width: 1200, height: 1850, qualityScore: 90, isDuplicate: false, selected: true, hash: 'd5f6a7' }
  ]);
  const [filterDuplicates, setFilterDuplicates] = useState<boolean>(true);
  const [minQuality, setMinQuality] = useState<number>(75);
  const [isBatchDownloading, setIsBatchDownloading] = useState<boolean>(false);
  const [downloadProgress, setDownloadProgress] = useState<number>(0);

  // AI Generator State
  const [aiPrompt, setAiPrompt] = useState<string>('Cyberpunk samurai warrior in neon Tokyo alley, masterpiece, highly detailed');
  const [aiGenerating, setAiGenerating] = useState<boolean>(false);
  const [aiSeconds, setAiSeconds] = useState<number>(0);
  const [aiResults, setAiResults] = useState<string[]>([
    'https://images.unsplash.com/photo-1607604276583-eef5d076aa5f?w=800&auto=format&fit=crop&q=80',
    'https://images.unsplash.com/photo-1563089145-599997674d42?w=800&auto=format&fit=crop&q=80'
  ]);
  const timerRef = useRef<any>(null);

  // Start AI generation with smooth timer
  const handleStartAiGeneration = () => {
    if (aiGenerating) return;
    setAiGenerating(true);
    setAiSeconds(0);
    timerRef.current = setInterval(() => {
      setAiSeconds(s => s + 1);
    }, 1000);

    setTimeout(() => {
      clearInterval(timerRef.current);
      setAiGenerating(false);
      setAiResults(prev => [
        'https://images.unsplash.com/photo-1579783900882-c0d3dad7b119?w=800&auto=format&fit=crop&q=80',
        ...prev
      ]);
    }, 3500);
  };

  // Scan URL for images (Webtoon Detector with pHash deduplication)
  const handleScanWebpage = () => {
    setIsScanning(true);
    setTimeout(() => {
      setIsScanning(false);
      // Simulate discovering high-res original images & filtering duplicates
      setDetectedImages([
        { id: 'img-1', url: 'https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=800', originalUrl: 'https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=3000', width: 1400, height: 2100, qualityScore: 99, isDuplicate: false, selected: true, hash: 'h1' },
        { id: 'img-2', url: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=800', originalUrl: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=3000', width: 1400, height: 2150, qualityScore: 97, isDuplicate: false, selected: true, hash: 'h2' },
        { id: 'img-dup', url: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=200', originalUrl: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?w=3000', width: 400, height: 600, qualityScore: 54, isDuplicate: true, selected: false, hash: 'h2' }, // duplicate hash
        { id: 'img-3', url: 'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=800', originalUrl: 'https://images.unsplash.com/photo-1534447677768-be436bb09401?w=3000', width: 1400, height: 2000, qualityScore: 94, isDuplicate: false, selected: true, hash: 'h3' },
        { id: 'img-4', url: 'https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=800', originalUrl: 'https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=3000', width: 1400, height: 2200, qualityScore: 91, isDuplicate: false, selected: true, hash: 'h4' },
      ]);
    }, 1200);
  };

  // Batch download selected images with 100% original quality
  const handleBatchDownload = () => {
    const selectedCount = detectedImages.filter(img => img.selected && (!filterDuplicates || !img.isDuplicate)).length;
    if (selectedCount === 0) return;

    setIsBatchDownloading(true);
    setDownloadProgress(0);

    const interval = setInterval(() => {
      setDownloadProgress(prev => {
        if (prev >= 100) {
          clearInterval(interval);
          setIsBatchDownloading(false);
          // Add to downloads
          setDownloads(d => [
            {
              id: Date.now().toString(),
              title: `Descarga Manual HD (${selectedCount} páginas originales)`,
              type: 'image_batch',
              date: 'Justo ahora',
              size: `${(selectedCount * 4.2).toFixed(1)} MB`,
              chapters: 1,
              thumbnail: detectedImages.find(img => img.selected)?.originalUrl || ''
            },
            ...d
          ]);
          return 100;
        }
        return prev + 25;
      });
    }, 400);
  };

  return (
    <div className={`min-h-screen ${darkMode ? 'bg-slate-950 text-slate-100' : 'bg-slate-50 text-slate-900'} flex flex-col transition-colors duration-200`}>
      
      {/* Top Header */}
      <header className="sticky top-0 z-40 flex items-center justify-between gap-8 px-6 py-4 border-b border-slate-800/60 bg-slate-950/80 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-gradient-to-tr from-rose-600 to-amber-500 flex items-center justify-center shadow-lg shadow-rose-600/20">
            <BookOpen className="w-5 h-5 text-white" />
          </div>
          <div>
            <span className="text-lg font-bold tracking-tight text-white block leading-tight">Kuro Library</span>
            <span className="text-xs text-slate-400 font-medium">v2.5 Pro Edition</span>
          </div>
        </div>

        <nav className="hidden md:flex items-center gap-2 bg-slate-900/80 p-1.5 rounded-xl border border-slate-800">
          <button 
            onClick={() => setActiveTab('library')}
            className={`px-4 py-2 text-xs font-semibold rounded-lg transition-all flex items-center gap-2 ${activeTab === 'library' ? 'bg-rose-600 text-white shadow-md' : 'text-slate-400 hover:text-white'}`}
          >
            <LibraryIcon className="w-4 h-4" /> Biblioteca
          </button>
          <button 
            onClick={() => setActiveTab('browser')}
            className={`px-4 py-2 text-xs font-semibold rounded-lg transition-all flex items-center gap-2 ${activeTab === 'browser' ? 'bg-rose-600 text-white shadow-md' : 'text-slate-400 hover:text-white'}`}
          >
            <Globe className="w-4 h-4" /> Navegador & URL
          </button>
          <button 
            onClick={() => setActiveTab('manual_select')}
            className={`px-4 py-2 text-xs font-semibold rounded-lg transition-all flex items-center gap-2 ${activeTab === 'manual_select' ? 'bg-rose-600 text-white shadow-md' : 'text-slate-400 hover:text-white'}`}
          >
            <CheckSquare className="w-4 h-4" /> Selección Manual HD
          </button>
          <button 
            onClick={() => setActiveTab('ai_generator')}
            className={`px-4 py-2 text-xs font-semibold rounded-lg transition-all flex items-center gap-2 ${activeTab === 'ai_generator' ? 'bg-rose-600 text-white shadow-md' : 'text-slate-400 hover:text-white'}`}
          >
            <Sparkles className="w-4 h-4" /> Generador IA
          </button>
          <button 
            onClick={() => setActiveTab('downloads')}
            className={`px-4 py-2 text-xs font-semibold rounded-lg transition-all flex items-center gap-2 ${activeTab === 'downloads' ? 'bg-rose-600 text-white shadow-md' : 'text-slate-400 hover:text-white'}`}
          >
            <Download className="w-4 h-4" /> Descargas ({downloads.length})
          </button>
        </nav>

        <div className="flex items-center gap-3">
          <button 
            onClick={() => setDarkMode(!darkMode)}
            className="p-2.5 rounded-xl bg-slate-900 border border-slate-800 text-slate-400 hover:text-white transition-colors"
            title="Cambiar tema"
          >
            {darkMode ? <Sparkles className="w-4 h-4 text-amber-400" /> : <Settings className="w-4 h-4" />}
          </button>
          <div className="w-9 h-9 rounded-full bg-slate-800 border border-slate-700 flex items-center justify-center font-bold text-xs text-rose-400">
            KL
          </div>
        </div>
      </header>

      {/* Main Content Area */}
      <main className="flex-1 max-w-7xl w-full mx-auto p-6">

        {/* 1. LIBRARY TAB */}
        {activeTab === 'library' && (
          <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
              <div>
                <h1 className="text-2xl font-bold tracking-tight text-white">Mi Biblioteca de Manga & Cómics</h1>
                <p className="text-sm text-slate-400">Tus colecciones sincronizadas y listas para lectura offline en alta calidad.</p>
              </div>
              <div className="flex items-center gap-3">
                <div className="relative">
                  <Search className="absolute left-3 top-2.5 w-4 h-4 text-slate-500" />
                  <input 
                    type="text"
                    placeholder="Buscar en biblioteca..."
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    className="bg-slate-900 border border-slate-800 rounded-xl pl-9 pr-4 py-2 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-rose-500 w-64"
                  />
                </div>
                <button 
                  onClick={() => setIsReading(true)}
                  className="px-4 py-2 bg-rose-600 hover:bg-rose-500 text-white rounded-xl text-sm font-semibold shadow-lg shadow-rose-600/20 transition-all flex items-center gap-2"
                >
                  <Play className="w-4 h-4 fill-white" /> Leer Último
                </button>
              </div>
            </div>

            {/* Library Grid */}
            <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-6">
              {libraryItems.map((item) => (
                <div key={item.id} className="group bg-slate-900/60 border border-slate-800 rounded-2xl overflow-hidden hover:border-slate-700 transition-all flex flex-col shadow-xl">
                  <div className="relative aspect-[3/4] overflow-hidden bg-slate-950">
                    <img 
                      src={item.cover} 
                      alt={item.title} 
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500"
                      referrerPolicy="no-referrer"
                    />
                    <div className="absolute inset-0 bg-gradient-to-t from-slate-950 via-transparent to-transparent opacity-80" />
                    <div className="absolute top-3 left-3 flex flex-wrap gap-1.5">
                      {item.tags.map(t => (
                        <span key={t} className="px-2 py-0.5 rounded-md bg-slate-900/80 backdrop-blur-md text-[10px] font-medium text-slate-300 border border-slate-700">
                          {t}
                        </span>
                      ))}
                    </div>
                    <div className="absolute bottom-3 left-3 right-3">
                      <span className="text-xs text-rose-400 font-semibold">{item.lastReadChapter}</span>
                      <h3 className="text-base font-bold text-white truncate">{item.title}</h3>
                    </div>
                  </div>
                  <div className="p-4 flex items-center justify-between bg-slate-900/90 border-t border-slate-800/80">
                    <span className="text-xs text-slate-400">{item.chaptersCount} capítulos</span>
                    <button 
                      onClick={() => {
                        setCurrentMangaTitle(`${item.title} - ${item.lastReadChapter}`);
                        setIsReading(true);
                      }}
                      className="px-3 py-1.5 bg-rose-600/20 hover:bg-rose-600 text-rose-300 hover:text-white rounded-lg text-xs font-semibold transition-colors flex items-center gap-1.5"
                    >
                      <BookOpen className="w-3.5 h-3.5" /> Leer
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* 2. BROWSER & MANGA BY URL TAB */}
        {activeTab === 'browser' && (
          <div className="space-y-6">
            <div>
              <h1 className="text-2xl font-bold tracking-tight text-white">Navegador Web & Manga por URL</h1>
              <p className="text-sm text-slate-400">Navega por cualquier sitio web, detecta automáticamente capítulos de Webtoon y descárgalos con calidad original.</p>
            </div>

            {/* URL Bar */}
            <div className="flex items-center gap-3 bg-slate-900 border border-slate-800 p-2 rounded-2xl shadow-lg">
              <Globe className="w-5 h-5 text-rose-500 ml-2" />
              <input 
                type="text"
                value={browserUrl}
                onChange={(e) => setBrowserUrl(e.target.value)}
                placeholder="Ingresa la URL del manga, webtoon o capítulo..."
                className="flex-1 bg-transparent border-none text-sm text-white placeholder-slate-500 focus:outline-none px-2"
              />
              <button 
                onClick={handleScanWebpage}
                disabled={isScanning}
                className="px-5 py-2.5 bg-rose-600 hover:bg-rose-500 text-white rounded-xl text-xs font-semibold transition-all flex items-center gap-2 shadow-md disabled:opacity-50"
              >
                {isScanning ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Search className="w-4 h-4" />}
                {isScanning ? 'Analizando...' : 'Analizar URL'}
              </button>
            </div>

            {/* Browser Preview Box */}
            <div className="bg-slate-900/60 border border-slate-800 rounded-3xl p-6 space-y-6 shadow-2xl">
              <div className="flex items-center justify-between border-b border-slate-800 pb-4">
                <div className="flex items-center gap-3">
                  <div className="w-3 h-3 rounded-full bg-rose-500 animate-pulse" />
                  <span className="text-sm font-semibold text-white">Motor Webtoon Activo: {browserUrl}</span>
                </div>
                <div className="flex items-center gap-2 text-xs text-slate-400">
                  <ShieldCheck className="w-4 h-4 text-emerald-400" /> Detección Inteligente pHash Habilitada
                </div>
              </div>

              {/* Detected Images Preview Grid */}
              <div className="space-y-4">
                <div className="flex items-center justify-between">
                  <h3 className="text-sm font-bold text-white flex items-center gap-2">
                    <Layers className="w-4 h-4 text-rose-400" /> Imágenes Detectadas en la Página ({detectedImages.length})
                  </h3>
                  <button 
                    onClick={() => setActiveTab('manual_select')}
                    className="text-xs font-semibold text-rose-400 hover:text-rose-300 flex items-center gap-1"
                  >
                    Abrir en Selección Manual <ArrowRight className="w-3.5 h-3.5" />
                  </button>
                </div>

                <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4">
                  {detectedImages.map((img) => (
                    <div key={img.id} className="relative group bg-slate-950 rounded-xl overflow-hidden border border-slate-800 aspect-[2/3]">
                      <img src={img.url} alt="Capítulo" className="w-full h-full object-cover" referrerPolicy="no-referrer" />
                      <div className="absolute top-2 left-2 bg-slate-900/90 backdrop-blur-md px-2 py-0.5 rounded text-[10px] font-bold text-emerald-400">
                        {img.qualityScore}% HD
                      </div>
                      {img.isDuplicate && (
                        <div className="absolute top-2 right-2 bg-amber-500/90 text-slate-950 px-1.5 py-0.5 rounded text-[9px] font-bold">
                          Duplicado
                        </div>
                      )}
                      <div className="absolute bottom-0 inset-x-0 bg-slate-950/80 backdrop-blur-md p-2 text-[10px] text-slate-300 truncate">
                        {img.width}x{img.height} px
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              <div className="flex justify-end gap-3 pt-4 border-t border-slate-800">
                <button 
                  onClick={() => {
                    setActiveTab('manual_select');
                  }}
                  className="px-5 py-2.5 bg-slate-800 hover:bg-slate-700 text-white rounded-xl text-xs font-semibold transition-colors flex items-center gap-2"
                >
                  <CheckSquare className="w-4 h-4 text-rose-400" /> Ir a Selección Manual y Ajustar
                </button>
                <button 
                  onClick={handleBatchDownload}
                  disabled={isBatchDownloading}
                  className="px-6 py-2.5 bg-rose-600 hover:bg-rose-500 text-white rounded-xl text-xs font-semibold transition-all shadow-lg shadow-rose-600/20 flex items-center gap-2"
                >
                  {isBatchDownloading ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Download className="w-4 h-4" />}
                  {isBatchDownloading ? `Descargando (${downloadProgress}%)` : 'Descargar Todo en Calidad Original'}
                </button>
              </div>
            </div>
          </div>
        )}

        {/* 3. MANUAL IMAGE SELECTION TAB */}
        {activeTab === 'manual_select' && (
          <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
              <div>
                <h1 className="text-2xl font-bold tracking-tight text-white">Selección Manual con Deduplicación pHash</h1>
                <p className="text-sm text-slate-400">Marca las páginas exactas que deseas conservar. Se descargan con su resolución y calidad original intacta (sin compresión).</p>
              </div>
              <div className="flex items-center gap-3">
                <button 
                  onClick={() => {
                    setDetectedImages(imgs => imgs.map(i => ({ ...i, selected: true })));
                  }}
                  className="px-3.5 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-xl text-xs font-semibold transition-colors"
                >
                  Marcar Todas
                </button>
                <button 
                  onClick={handleBatchDownload}
                  disabled={isBatchDownloading}
                  className="px-5 py-2 bg-rose-600 hover:bg-rose-500 text-white rounded-xl text-xs font-semibold transition-all shadow-lg shadow-rose-600/20 flex items-center gap-2"
                >
                  <Download className="w-4 h-4" />
                  {isBatchDownloading ? `Guardando (${downloadProgress}%)` : `Descargar Seleccionadas (${detectedImages.filter(i => i.selected).length})`}
                </button>
              </div>
            </div>

            {/* Filter controls */}
            <div className="bg-slate-900/80 border border-slate-800 p-4 rounded-2xl flex flex-wrap items-center justify-between gap-4">
              <div className="flex items-center gap-6">
                <label className="flex items-center gap-2 text-xs font-medium text-slate-300 cursor-pointer">
                  <input 
                    type="checkbox" 
                    checked={filterDuplicates}
                    onChange={(e) => setFilterDuplicates(e.target.checked)}
                    className="w-4 h-4 rounded border-slate-700 text-rose-600 focus:ring-rose-500 bg-slate-950"
                  />
                  Ocultar imágenes duplicadas (hash perceptual pHash)
                </label>
                <div className="flex items-center gap-2 text-xs text-slate-400">
                  <span>Calidad mínima:</span>
                  <input 
                    type="range" 
                    min="50" 
                    max="99" 
                    value={minQuality}
                    onChange={(e) => setMinQuality(Number(e.target.value))}
                    className="accent-rose-600 w-28"
                  />
                  <span className="font-bold text-white">{minQuality}%</span>
                </div>
              </div>
              <span className="text-xs text-emerald-400 font-semibold flex items-center gap-1.5">
                <ShieldCheck className="w-4 h-4" /> Prioridad de URL original (srcset / currentSrc) activa
              </span>
            </div>

            {/* Selection Grid */}
            <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4">
              {detectedImages.map((img) => {
                if (filterDuplicates && img.isDuplicate) return null;
                if (img.qualityScore < minQuality) return null;

                return (
                  <div 
                    key={img.id}
                    onClick={() => {
                      setDetectedImages(imgs => imgs.map(i => i.id === img.id ? { ...i, selected: !i.selected } : i));
                    }}
                    className={`relative group bg-slate-900 border rounded-2xl overflow-hidden cursor-pointer transition-all ${img.selected ? 'border-rose-500 ring-2 ring-rose-500/30' : 'border-slate-800 opacity-60'}`}
                  >
                    <div className="aspect-[2/3] overflow-hidden bg-slate-950 relative">
                      <img src={img.originalUrl} alt="Página HD" className="w-full h-full object-cover group-hover:scale-105 transition-transform" referrerPolicy="no-referrer" />
                      <div className="absolute top-2 left-2 z-10">
                        {img.selected ? (
                          <div className="w-6 h-6 rounded-lg bg-rose-600 flex items-center justify-center text-white shadow-md">
                            <Check className="w-3.5 h-3.5" />
                          </div>
                        ) : (
                          <div className="w-6 h-6 rounded-lg bg-slate-900/80 border border-slate-700 flex items-center justify-center text-slate-400">
                            <Square className="w-3.5 h-3.5" />
                          </div>
                        )}
                      </div>
                      <div className="absolute top-2 right-2 bg-slate-950/80 backdrop-blur-md px-2 py-0.5 rounded text-[10px] font-bold text-emerald-400">
                        {img.qualityScore}% HD
                      </div>
                    </div>
                    <div className="p-3 bg-slate-900 flex items-center justify-between text-xs">
                      <span className="text-slate-400 font-mono">{img.width}x{img.height}</span>
                      <span className="text-rose-400 font-semibold">{img.selected ? 'Seleccionada' : 'Omitida'}</span>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        )}

        {/* 4. AI GENERATOR TAB */}
        {activeTab === 'ai_generator' && (
          <div className="space-y-6">
            <div>
              <h1 className="text-2xl font-bold tracking-tight text-white">Generador Local de Arte e Imágenes AI</h1>
              <p className="text-sm text-slate-400">Genera portadas y fondos personalizados para tu biblioteca con alta velocidad y contador optimizado.</p>
            </div>

            <div className="bg-slate-900/60 border border-slate-800 rounded-3xl p-6 space-y-6 shadow-2xl">
              <div>
                <label className="block text-xs font-semibold text-slate-300 mb-2">Prompt de Generación</label>
                <div className="flex gap-3">
                  <input 
                    type="text"
                    value={aiPrompt}
                    onChange={(e) => setAiPrompt(e.target.value)}
                    placeholder="Describe la imagen que deseas generar..."
                    className="flex-1 bg-slate-950 border border-slate-800 rounded-xl px-4 py-3 text-sm text-white placeholder-slate-500 focus:outline-none focus:border-rose-500"
                  />
                  <button 
                    onClick={handleStartAiGeneration}
                    disabled={aiGenerating}
                    className="px-6 py-3 bg-rose-600 hover:bg-rose-500 text-white rounded-xl text-sm font-semibold transition-all shadow-lg shadow-rose-600/20 flex items-center gap-2 disabled:opacity-50"
                  >
                    {aiGenerating ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Sparkles className="w-4 h-4" />}
                    {aiGenerating ? `Generando (${aiSeconds}s)...` : 'Generar Imagen'}
                  </button>
                </div>
              </div>

              {aiGenerating && (
                <div className="p-4 rounded-2xl bg-slate-950 border border-slate-800 flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div className="w-3 h-3 rounded-full bg-amber-500 animate-ping" />
                    <span className="text-xs text-slate-300 font-medium">Renderizando arte con IA (optimizado para máxima velocidad)...</span>
                  </div>
                  <span className="text-xs font-mono font-bold text-amber-400">{aiSeconds}s transcurridos</span>
                </div>
              )}

              {/* Gallery */}
              <div className="space-y-4">
                <h3 className="text-sm font-bold text-white">Creaciones Recientes</h3>
                <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-6">
                  {aiResults.map((url, idx) => (
                    <div key={idx} className="group relative aspect-video sm:aspect-square bg-slate-950 rounded-2xl overflow-hidden border border-slate-800 shadow-xl">
                      <img src={url} alt="AI Art" className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500" referrerPolicy="no-referrer" />
                      <div className="absolute inset-0 bg-gradient-to-t from-slate-950 via-transparent to-transparent opacity-80" />
                      <div className="absolute bottom-3 left-3 right-3 flex items-center justify-between">
                        <span className="text-xs text-slate-300 font-medium">Arte IA #{idx + 1}</span>
                        <button 
                          onClick={() => {
                            setDownloads(d => [{
                              id: Date.now().toString(),
                              title: `Arte IA #${idx + 1} (${aiPrompt.slice(0, 20)}...)`,
                              type: 'ai_art',
                              date: 'Justo ahora',
                              size: '3.4 MB',
                              chapters: 1,
                              thumbnail: url
                            }, ...d]);
                          }}
                          className="px-3 py-1.5 bg-rose-600 hover:bg-rose-500 text-white rounded-lg text-xs font-semibold shadow-md transition-colors flex items-center gap-1.5"
                        >
                          <Download className="w-3.5 h-3.5" /> Guardar
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* 5. DOWNLOADS TAB */}
        {activeTab === 'downloads' && (
          <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
              <div>
                <h1 className="text-2xl font-bold tracking-tight text-white">Gestor de Descargas & Almacenamiento</h1>
                <p className="text-sm text-slate-400">Abre tus archivos descargados directamente en el visor de Kuro o expórtalos al dispositivo.</p>
              </div>
              <div className="flex items-center gap-3 text-xs text-slate-400 bg-slate-900 border border-slate-800 px-4 py-2.5 rounded-xl">
                <HardDrive className="w-4 h-4 text-rose-500" /> Almacenamiento Libre: <span className="text-white font-bold">128 GB</span>
              </div>
            </div>

            <div className="space-y-3">
              {downloads.map((item) => (
                <div key={item.id} className="bg-slate-900/60 border border-slate-800 rounded-2xl p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-xl">
                  <div className="flex items-center gap-4">
                    <img src={item.thumbnail} alt="" className="w-14 h-14 rounded-xl object-cover border border-slate-800" referrerPolicy="no-referrer" />
                    <div>
                      <h3 className="text-sm font-bold text-white">{item.title}</h3>
                      <div className="flex items-center gap-3 text-xs text-slate-400 mt-1">
                        <span>{item.date}</span>
                        <span>·</span>
                        <span className="text-rose-400 font-semibold">{item.size}</span>
                        <span>·</span>
                        <span>{item.chapters} elementos</span>
                      </div>
                    </div>
                  </div>

                  <div className="flex items-center gap-2">
                    <button 
                      onClick={() => setIsReading(true)}
                      className="px-4 py-2 bg-rose-600 hover:bg-rose-500 text-white rounded-xl text-xs font-semibold shadow-md transition-colors flex items-center gap-1.5"
                    >
                      <BookOpen className="w-3.5 h-3.5" /> Abrir en Kuro
                    </button>
                    <button 
                      onClick={() => alert('Archivo exportado correctamente al almacenamiento del dispositivo.')}
                      className="px-4 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-xl text-xs font-semibold transition-colors flex items-center gap-1.5"
                    >
                      <ExternalLink className="w-3.5 h-3.5" /> Enviar a Dispositivo
                    </button>
                    <button 
                      onClick={() => setDownloads(downloads.filter(d => d.id !== item.id))}
                      className="p-2 bg-slate-900 hover:bg-rose-600/20 text-slate-400 hover:text-rose-400 rounded-xl transition-colors"
                      title="Eliminar descarga"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

      </main>

      {/* MANGA & BOOK READER MODAL / VIEW */}
      {isReading && (
        <div className={`fixed inset-0 z-50 bg-slate-950 flex flex-col transition-all duration-300 ${readerFullscreen ? 'p-0' : 'p-0'}`}>
          
          {/* Top Header Controls (Hidden on tap) */}
          {showReaderControls && (
            <div className="absolute top-0 inset-x-0 z-20 flex items-center justify-between p-4 bg-gradient-to-b from-slate-950 via-slate-950/80 to-transparent transition-opacity">
              <div className="flex items-center gap-3">
                <button 
                  onClick={() => setIsReading(false)}
                  className="p-2.5 rounded-xl bg-slate-900/80 border border-slate-800 text-slate-300 hover:text-white backdrop-blur-md"
                >
                  <ChevronLeft className="w-5 h-5" />
                </button>
                <div>
                  <h2 className="text-sm font-bold text-white truncate max-w-md">{currentMangaTitle}</h2>
                  <span className="text-xs text-rose-400 font-medium">Capítulo {currentChapterNum} · Página {currentPage} de {totalPages}</span>
                </div>
              </div>

              <div className="flex items-center gap-3">
                {/* Translation Overlay Toggle Button */}
                <button 
                  onClick={() => setIsTranslating(!isTranslating)}
                  className={`px-4 py-2 rounded-xl text-xs font-semibold transition-all flex items-center gap-2 backdrop-blur-md ${isTranslating ? 'bg-amber-600 text-white shadow-lg shadow-amber-600/30' : 'bg-slate-900/80 border border-slate-800 text-slate-300 hover:text-white'}`}
                >
                  <Languages className="w-4 h-4" /> {isTranslating ? 'Traducción Activa' : 'Traducir Manga'}
                </button>

                <button 
                  onClick={() => setReaderFullscreen(!readerFullscreen)}
                  className="p-2.5 rounded-xl bg-slate-900/80 border border-slate-800 text-slate-300 hover:text-white backdrop-blur-md"
                  title="Pantalla Completa"
                >
                  {readerFullscreen ? <Minimize2 className="w-4 h-4" /> : <Maximize2 className="w-4 h-4" />}
                </button>
              </div>
            </div>
          )}

          {/* Translation Controls Bar (When active) */}
          {isTranslating && showReaderControls && (
            <div className="absolute top-16 inset-x-0 z-20 bg-amber-950/90 border-b border-amber-800/60 p-3 flex items-center justify-center gap-4 text-xs backdrop-blur-md">
              <span className="font-bold text-amber-200">Traductor Google Manga:</span>
              <div className="flex items-center gap-2">
                <span className="text-amber-300">Origen:</span>
                <select 
                  value={sourceLang} 
                  onChange={(e) => setSourceLang(e.target.value)}
                  className="bg-amber-900 border border-amber-700 rounded-lg px-2 py-1 text-white"
                >
                  <option value="auto">Detectar (Coreano / Japonés)</option>
                  <option value="ko">Coreano</option>
                  <option value="ja">Japonés</option>
                  <option value="en">Inglés</option>
                </select>
              </div>
              <div className="flex items-center gap-2">
                <span className="text-amber-300">Destino:</span>
                <select 
                  value={targetLang} 
                  onChange={(e) => setTargetLang(e.target.value)}
                  className="bg-amber-900 border border-amber-700 rounded-lg px-2 py-1 text-white"
                >
                  <option value="es">Español</option>
                  <option value="en">Inglés</option>
                </select>
              </div>
              <span className="text-amber-300/80 text-[11px]">(Capítulo {currentChapterNum} analizado y traducido automáticamente)</span>
            </div>
          )}

          {/* Reader Viewport Area (Immersive single tap in center to toggle controls & fullscreen) */}
          <div 
            onClick={() => setShowReaderControls(!showReaderControls)}
            className="flex-1 flex items-center justify-center overflow-auto p-0 relative cursor-pointer bg-black"
          >
            <div className="relative max-w-4xl w-full h-full flex flex-col items-center justify-center">
              <img 
                src="https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=1600&auto=format&fit=crop&q=80" 
                alt="Lector Manga" 
                className="max-h-full max-w-full object-contain shadow-2xl"
                referrerPolicy="no-referrer"
              />

              {/* Simulated Translation Overlay Box */}
              {isTranslating && (
                <div className="absolute top-1/3 left-1/2 -translate-x-1/2 bg-amber-500/95 text-slate-950 font-bold px-4 py-2 rounded-xl shadow-2xl text-sm border-2 border-amber-300 animate-fadeIn">
                  [Traducción Cap. {currentChapterNum}] ¡Al fin despertaste, Monarca de las Sombras!
                </div>
              )}
            </div>
          </div>

          {/* Bottom Reader Navigation Toolbar (Hidden on tap) */}
          {showReaderControls && (
            <div className="absolute bottom-0 inset-x-0 z-20 flex items-center justify-between p-4 bg-gradient-to-t from-slate-950 via-slate-950/80 to-transparent backdrop-blur-md">
              <div className="flex items-center gap-3">
                <button 
                  onClick={(e) => { e.stopPropagation(); setCurrentPage(p => Math.max(1, p - 1)); }}
                  className="px-4 py-2 rounded-xl bg-slate-900 border border-slate-800 text-white text-xs font-semibold flex items-center gap-1.5 hover:bg-slate-800"
                >
                  <ChevronLeft className="w-4 h-4" /> Anterior
                </button>
                <span className="text-xs text-slate-300 font-mono">Página {currentPage} / {totalPages}</span>
                <button 
                  onClick={(e) => { e.stopPropagation(); setCurrentPage(p => Math.min(totalPages, p + 1)); }}
                  className="px-4 py-2 rounded-xl bg-slate-900 border border-slate-800 text-white text-xs font-semibold flex items-center gap-1.5 hover:bg-slate-800"
                >
                  Siguiente <ChevronRight className="w-4 h-4" />
                </button>
              </div>

              <div className="flex items-center gap-3">
                <button 
                  onClick={(e) => { e.stopPropagation(); setCurrentChapterNum(c => Math.max(1, c - 1)); }}
                  className="px-3 py-2 rounded-xl bg-slate-900 border border-slate-800 text-slate-300 text-xs font-semibold hover:text-white"
                >
                  Capítulo Anterior
                </button>
                <button 
                  onClick={(e) => { e.stopPropagation(); setCurrentChapterNum(c => c + 1); }}
                  className="px-3 py-2 rounded-xl bg-slate-900 border border-slate-800 text-slate-300 text-xs font-semibold hover:text-white"
                >
                  Capítulo Siguiente
                </button>
              </div>
            </div>
          )}

        </div>
      )}

    </div>
  );
}

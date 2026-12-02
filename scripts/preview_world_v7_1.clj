(let [args *command-line-args*]
  (binding [*command-line-args* ["--library"]]
    (load-file "scripts/preview_world_v7.clj"))
  (def selected (set args)))

(require '[settlement.landscape :as landscape])

(def southern-scenes
  [["04-mountain-ridges" [35 73]]
   ["05-snowy-summits" [31 93]]
   ["06-foothills" [35 61]]
   ["07-between-mountains" [6 88] :actor]
   ["08-mountain-pass" [14 68] :actor]
   ["09-mountain-valley" [20 94] :actor]
   ["10-lake-and-waterfall" [29 67]]
   ["11-long-gorge" [63 86]]
   ["12-canyon-fork" [70 81]]
   ["13-inside-canyon" [60 86] :actor]
   ["14-high-walls" [72 96]]
   ["15-desert-plateau" [64 91]]
   ["17-biome-transition" [65 60]]])

(def southern-overviews
  [["01-map-overview" [0 0 config/world-width config/world-height]]
   ["02-mountain-overview" [0 50 48 100]]
   ["03-canyon-overview" [52 50 100 100]]])

(defn wanted? [name] (or (empty? selected) (selected name)))

(defn side-by-side! [baseline candidate]
  (let [^BufferedImage before (ImageIO/read (io/file baseline "01-map-overview.png"))
        ^BufferedImage after (ImageIO/read (io/file candidate "01-map-overview.png"))
        middle (quot (.getHeight after) 2)
        width (quot (.getWidth after) 2)
        height (quot middle 2)
        out (BufferedImage. (* 2 width) height BufferedImage/TYPE_INT_RGB)
        g (.createGraphics out)]
    (try
      (.setRenderingHint g RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
      (.drawImage g before 0 0 width height 0 middle (.getWidth before) (.getHeight before) nil)
      (.drawImage g after width 0 (* 2 width) height 0 middle (.getWidth after) (.getHeight after) nil)
      (ImageIO/write out "png" (io/file candidate "18-v7_0-v7_1.png"))
      (finally (.dispose g)))))

(let [version (System/getProperty "settlement.world.version")
      baseline (io/file (or (System/getenv "TEMP") ".settlement") "settlement-v7_1-baseline")
      candidate (io/file "docs/previews/world_v7_1")
      current? (= version "7.1")
      scenes (concat southern-scenes
                     (map-indexed (fn [i position] [(str "16-oasis-" (inc i)) position])
                                  landscape/oasis-sites))]
  (assert (#{"7.0" "7.1"} version) "Specify settlement.world.version=7.0 or 7.1")
  (assert (= current? (boolean (:southern-art render/game-scenery)))
          "The active renderer does not match the requested preview version")
  (binding [*output* (if current? candidate baseline)]
    (capture-scenes! (str "Settlement | World V" version)
                     (mapv (fn [[name position actor?]]
                             [name position
                              (when actor?
                                (or (first (filter #(world/free-cell? (world/get-world) %) (near position 11)))
                                    (throw (ex-info "No standable cell for preview" {:scene name}))))])
                           scenes)
                     selected)
    (doseq [[name bounds] southern-overviews :when (wanted? name)]
      (overview! name (mapv #(* config/tile-size %) bounds)))
    (when (and current? (wanted? "18-v7_0-v7_1"))
      (side-by-side! baseline candidate))))
(shutdown-agents)

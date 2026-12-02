(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_canyon_region.clj"))

(require '[settlement.forest-overhaul :as forest]
         '[settlement.landscape :as landscape])

(defn canopy-cell []
  (let [layers (render/scene-sprites layout/initial-objects
                                   (render/camera {:x 13 :y 37} 900 650) render/game-scenery)]
    (or (first
         (for [[x y :as p] (near [13 37] 5)
               :when (not (layout/initial-objects p))
               :let [{px :x py :y feet :foot-y}
                     (first (render/player-markers {1 {:x x :y y}}))]
               :when (some (fn [{:keys [forest-tree? ^BufferedImage image width height]
                                 lx :x ly :y depth :foot-y}]
                             (let [sx (- px lx) sy (- py ly)]
                               (and forest-tree? (<= feet depth)
                                    (<= 0 sx (dec width)) (<= 0 sy (dec height))
                                    (> (unsigned-bit-shift-right (.getRGB image sx sy) 24) 160))))
                           layers)]
           p))
        (throw (ex-info "No canopy over a walkable cell" {})))))

(def forest-scenes
  [["07-deciduous" [13 37] [13 38]]
   ["08-conifer" [38 37] [37 37]]
   ["09-mixed" [73 7] [73 7]]
   ["10-clearing" [8 28] nil]
   ["11-trail" [12 16] nil]
   ["12-camp" [18 18] nil :camp]
   ["13-plains-edge" [55 28] nil]
   ["14-under-canopy" (canopy-cell) (canopy-cell)]])

(defn catalog! [folder filename tiles columns span labels]
  (SwingUtilities/invokeAndWait
   (fn []
     (let [rows (quot (+ (count tiles) (dec columns)) columns)
           width (* columns span) height (* rows span)
           image (BufferedImage. width height BufferedImage/TYPE_INT_RGB)
           panel (proxy [javax.swing.JPanel] []
                   (paintComponent [^java.awt.Graphics2D g]
                     (.setColor g (java.awt.Color. 49 57 43))
                     (.fillRect g 0 0 width height)
                     (.setRenderingHint g RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
                     (doseq [[i ^BufferedImage tile] (map-indexed vector tiles)
                             :let [x (* span (mod i columns)) y (* span (quot i columns))]]
                       (.drawImage g tile x y (- span 18) (- span 18) nil)
                       (.setColor g (java.awt.Color. 226 222 196))
                       (.drawString g (get labels i (str (inc i))) (+ x 6) (+ y span -5)))))
           g (.createGraphics image)]
       (.setSize panel width height)
       (try (.paint panel g) (finally (.dispose g)))
       (ImageIO/write image "png" (io/file folder (str filename ".png")))))))

(let [folder (io/file "docs/previews/world_v7_2_1")
      selected (set *command-line-args*)]
  (.mkdirs folder)
  (binding [*output* folder]
    (with-redefs [capture! capture-canyon!]
      (capture-scenes! "Settlement | World V7.2.1" forest-scenes selected))
    (when (empty? selected)
      (doseq [[name bounds] [["01-world" [0 0 6400 6400]]
                             ["02-northwest" [0 0 3200 3200]]
                             ["03-northeast" [3200 0 6400 3200]]]]
        (overview! name bounds))
      (catalog! folder "04-trees" @forest/trees 9 144
                (vec (for [name ["Oak" "Birch" "Maple" "Aspen" "Willow" "Pine" "Spruce" "Fir" "Larch"]
                           age ["young" "mature" "old"]] (str name " / " age))))
      (catalog! folder "05-understory" @forest/undergrowth 9 88
                (vec (for [name ["Berries" "Fern" "Sapling" "Flowers" "Fungi" "Moss" "Stump" "Twigs"
                                 "Log" "Roots" "Stones" "Leaves" "Cones" "Grass" "Bracket fungi"
                                 "Seedlings" "Needles" "Lichen"], i [1 2]] (str name " " i))))
      (catalog! folder "06-surfaces" @forest/soil 6 116 [])
      (let [image (ImageIO/read (io/file folder "01-world.png"))
            g (.createGraphics image)]
        (try
          (doseq [[x y] (keys layout/initial-objects)]
            (.setColor g (cond (landscape/wet-cells [x y]) (java.awt.Color. 25 101 154 151)
                               :else (java.awt.Color. 93 38 34 151)))
            (.fillRect g (* x 16) (* y 16) 16 16))
          (finally (.dispose g)))
        (ImageIO/write image "png" (io/file folder "15-collisions.png")))
      (comparison! folder "16-comparison" 2
                   [["../world_v7_1_final/04-deciduous" "V7.1.4"]
                    ["07-deciduous" "V7.2.1"]
                    ["../world_v7_1_final/05-conifer" "V7.1.4"]
                    ["08-conifer" "V7.2.1"]]))))
(shutdown-agents)

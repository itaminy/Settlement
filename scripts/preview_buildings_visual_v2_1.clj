(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_buildings_visual_v2.clj"))

(def v21-output (io/file "docs/previews/buildings_visual_v2_1"))
(def v20-models visual-models)
(def v20-landmark landmark-sprite)
(def v20-layer visual-layer)
(def v21-models
  (delay
    (let [root "images/buildings_visual_v2_1/"
          entries (edn/read-string (slurp (io/resource (str root "models.edn"))))
          pages (into {}
                      (for [page (distinct (map :page entries))
                            :let [^BufferedImage source (ImageIO/read (io/resource (str root "atlas-" page ".png")))
                                  target (BufferedImage. (.getWidth source) (.getHeight source)
                                                         BufferedImage/TYPE_INT_ARGB_PRE)
                                  g (.createGraphics target)]]
                        (do (try (.drawImage g source 0 0 nil) (finally (.dispose g)))
                            [page target])))]
      (into {} (map (fn [{:keys [id page bounds] :as item}]
                      (let [[x y w h] bounds]
                        [id (assoc item :image (.getSubimage ^BufferedImage (pages page) x y w h))]))
                    entries)))))

(def v21-shadow
  (memoize
   (fn [width depth reach]
     (let [image (BufferedImage. (+ width reach 12) (+ depth 15) BufferedImage/TYPE_INT_ARGB_PRE)
           g (.createGraphics image)]
       (try
         (doseq [[x y w h opacity] [[4 4 (+ width reach 4) (+ depth 9) 20]
                                     [3 5 (+ width (quot reach 2)) (+ depth 5) 22]
                                     [2 7 width depth 35]]]
           (.setColor g (Color. 36 35 23 opacity))
           (.fillRoundRect g x y w h 9 8))
         (finally (.dispose g)))
       image))))

(defn v21-layer [id x y]
  (let [layer (v20-layer id x y)]
    (if-not (:building? layer)
      layer
      (let [{:keys [base height]} (@v21-models id)
            [left back right front] base
            width (max 12 (- right left 10))
            depth (max 8 (quot (- front back) 2))
            reach (min 26 (int (* height 6)))]
        (assoc layer :forest-shadow {:image (v21-shadow width depth reach)
                                     :x (+ x left 3) :y (+ y (- front depth 11))})))))

(defn with-v21 [run]
  (let [prior render/scene-sprites
        depth-key (juxt :foot-y :x :kind)]
    (with-redefs [visual-models v21-models visual-layer v21-layer
                  landmark-sprite (memoize (fn [id x y]
                                             (assoc (visual-layer id x (- y (get-in @v21-models [id :base 3])))
                                                    :model nil :showcase-landmark? true)))
                  render/scene-sprites
                  (fn
                    ([objects camera] (render/scene-sprites objects camera {}))
                    ([objects camera scenery]
                     (let [existing (prior objects camera scenery)
                           extra (filterv #(render/intersects? camera %) @preview-assets)]
                       (if (seq extra)
                         (mapv second (sort-by first
                                               (map #(vector (depth-key %) %)
                                                    (into extra (map showcase-landmark) existing))))
                         existing))))]
      (run))))

(def v21-catalogs
  (mapv (fn [[i [_ category columns span]]]
          [(format "%02d-%s" (inc i) category) category columns (max span 126)])
        (map-indexed vector catalog-specs)))

(defn original-scene [id new-id]
  (assoc (first (filter #(= id (first %)) scene-specs)) 0 new-id))

(def v21-scenes
  [(original-scene "06-forest-village" "08-forest-village")
   (original-scene "07-developed" "09-developed")
   (original-scene "08-market" "10-market")
   (original-scene "09-industry" "11-industry")
   ["12-housing" [25 25] [23 25] [["manor" 0 -4] ["timber-storey" -4 1]
                                  ["stone-storey" 4 0] ["porch-house" 5 4] ["log-house" -4 4]
                                  ["small-timber-house" 5 -4] ["roofed-well" -2 2] ["bench" 0 3]]]
   (original-scene "11-fortified" "13-fortified")
   ["14-stone-fort" [24 42] [24 45] :walls]
   ["15-timber-fort" [24 42] [24 45] :walls]
   (original-scene "12-riverside" "16-riverside")
   (original-scene "10-farm" "17-farm")
   (original-scene "17-depth" "18-depth")
   ["19-teams" [25 25] [24 25] [["small-timber-house" -5 -1 :blue] ["small-timber-house" 2 -1 :red]
                                 ["small-timber-house" 7 -1] ["lamp" 0 1] ["great-hall" 0 -5]]]])

(defn v21-state [[id :as spec]]
  (cond
    (= id "16-riverside") (settlement-state (assoc spec 0 "12-riverside"))
    (= id "15-timber-fort")
    (update (settlement-state spec) :placements
            (fn [items]
              (mapv (fn [[model x y team]]
                      [(get {"stone-gate" "reinforced-gate"
                             "stone-wall--straight" "timber-wall--straight"
                             "stone-wall--corner" "timber-wall--corner"
                             "fortified-tower" "wood-watchtower"} model model) x y team])
                    items)))
    (= id "14-stone-fort")
    (update (settlement-state spec) :placements
            (fn [items] (mapv (fn [[model x y team]]
                                [(if (= model "high-watchtower") "stone-watchtower" model) x y team])
                              items)))
    :else (settlement-state spec)))

(defn capture-v21-comparison! []
  (let [scratch (io/file ".settlement/buildings-v21-comparison")
        original (assoc (staged-state :gameplay) :placements [])
        builds (filter (comp buildings/building? val) (:objects original))
        variants {"house" "small-timber-house" "sawmill" "small-sawmill" "watchtower" "wood-watchtower"}
        placements (mapv (fn [[[x y] {:keys [kind team]}]]
                           [(get variants (name kind) "hut") (+ (* x 64) 32) (+ (* y 64) 37) team])
                         builds)
        newer (assoc original :placements placements :objects (apply dissoc (:objects original) (map key builds)))]
    (.mkdirs scratch)
    (binding [*output* scratch]
      (capture-settlement! ["world" [25 25]] original)
      (with-redefs [visual-models v20-models visual-layer v20-layer landmark-sprite v20-landmark]
        (capture-settlement! ["v20" [25 25]] newer))
      (capture-settlement! ["v21" [25 25]] newer))
    (comparison! v21-output "20-comparison" 3
                 [["../../../.settlement/buildings-v21-comparison/world" "World V7.2 Final"]
                  ["../../../.settlement/buildings-v21-comparison/v20" "Buildings Visual V2.0"]
                  ["../../../.settlement/buildings-v21-comparison/v21" "Buildings Visual V2.1"]])))

(defn capture-v21! []
  (.mkdirs v21-output)
  (binding [*output* v21-output]
    (doseq [[id category columns span] v21-catalogs]
      (capture-catalog! id (models-in category) columns span))
    (doseq [spec v21-scenes]
      (capture-settlement! spec (v21-state spec)))
    (capture-v21-comparison!)))

(defn view-v21! [verify?]
  (let [done (promise)
        scenes (into {} (map (juxt first identity)) v21-scenes)
        ids (mapv first (concat v21-catalogs v21-scenes [["20-comparison"]]))]
    (SwingUtilities/invokeAndWait
     (fn []
       (let [window (JFrame. "Settlement | Buildings Visual V2.1")
             picker (JComboBox. (into-array String ids))
             panel (JPanel. (BorderLayout.))
             update! (fn []
                       (let [id (.getSelectedItem picker)
                             ^BorderLayout arrangement (.getLayout panel)]
                         (when-let [current (.getLayoutComponent arrangement BorderLayout/CENTER)]
                           (.remove panel current))
                         (.add panel
                               (if-let [[_ [x y] :as spec] (scenes id)]
                                 (let [{:keys [placements players objects]} (v21-state spec)
                                       map-panel (gui/create-map-panel x y)]
                                   (show-placements! placements)
                                   (gui/set-map-scenery! map-panel render/game-scenery)
                                   (gui/prime-map-viewport! map-panel
                                     (render/prepare-viewport nil objects
                                       (render/camera {:x x :y y} 1440 800) render/game-scenery))
                                   (gui/update-map map-panel players objects)
                                   map-panel)
                                 (let [path (io/file v21-output (str id ".png"))]
                                   (JScrollPane. (if (.isFile path)
                                                  (JLabel. (ImageIcon. (.getAbsolutePath path)))
                                                  (JLabel. "Capture the Swing scenes first.")))))
                               BorderLayout/CENTER)
                         (.revalidate panel)
                         (.repaint panel)))]
         (.add panel picker BorderLayout/NORTH)
         (.addActionListener picker (reify java.awt.event.ActionListener
                                      (actionPerformed [_ _] (update!))))
         (.addWindowListener window (proxy [java.awt.event.WindowAdapter] []
                                      (windowClosed [_] (deliver done true))))
         (.setDefaultCloseOperation window WindowConstants/DISPOSE_ON_CLOSE)
         (.setContentPane window panel)
         (.setSize window 1440 850)
         (update!)
         (.setVisible window true)
         (when verify?
           (try (.setSelectedIndex picker 13)
                (.setSelectedIndex picker 19)
                (assert (= 20 (.getItemCount picker)))
                (finally (.dispose window)))))))
    @done))

(when-not (= ["--library"] (vec *command-line-args*))
  (let [mode (first *command-line-args*)]
    (case mode
      "--interactive" (with-v21 #(view-v21! false))
      "--verify-viewer" (with-v21 #(view-v21! true))
      (with-v21 capture-v21!)))
  (shutdown-agents))

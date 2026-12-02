(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_forest_visual_v2.clj"))
(load-file "scripts/buildings_visual_v2.clj")

(require '[settlement.buildings :as buildings])
(import '[java.awt BorderLayout]
        '[javax.swing JComboBox ImageIcon JPanel JScrollPane WindowConstants])

(def village
  [["hut" -4 1] ["thatch-house" -1 -3] ["log-house" 3 2]
   ["porch-house" 5 -2] ["roofed-well" 1 1] ["woodpile" -4 2]
   ["bench" 0 2] ["lamp" 2 -1] ["handcart" 3 4]])
(def town
  [["great-hall" 0 -4] ["covered-market" -5 0] ["tavern" 5 0]
   ["large-timber-house" -7 -5] ["manor" 7 -5] ["granary" 7 4]
   ["stone-storehouse" -7 4] ["market-tent" -2 2] ["roofed-well" 1 0]
   ["lamp" -2 -1] ["stall" 3 2] ["freight-wagon" 6 3]
   ["crate-stack" -6 3] ["basket" -1 3] ["produce-basket" 1 3]])
(def market
  [["small-hall" 0 -4] ["market-tent" -4 0] ["covered-market" 4 0]
   ["stall" -2 2] ["market-cart" 2 3] ["bench" 1 -1]
   ["produce-basket" -3 2] ["jug-set" 3 3] ["lamp" 0 0] ["well" -2 -1]])
(def works
  [["large-sawmill" -5 -2] ["smithy" 1 -3] ["carpentry" 6 -2]
   ["masonry" -6 3] ["bakery" -1 3] ["pottery" 5 3]
   ["woodpile" -5 1] ["workbench" 3 2] ["anvil" 1 0] ["firepit" -2 0]
   ["crate-stack" 7 1] ["barrel-stack" -3 4]])
(def farms
  [["farmstead" -4 -2] ["stable" 4 -2] ["windmill" 6 3]
   ["granary" -5 3] ["hayrick" -2 3] ["hay-bale" 1 3]
   ["stone-fence" -1 0] ["timber-fence" 2 0] ["grain-sack" 3 3]
   ["sack-stack" 0 4] ["shelter" 4 4]])

(defn fortifications [[cx cy]]
  (let [x (+ (* 64 cx) 12) y (+ (* 64 cy) 160)
        wall-id "stone-wall--straight"
        [dx dy] (:module-step (@visual-models wall-id))]
    (into (blueprint [cx cy] [["fortified-tower" -6 -2] ["high-watchtower" 7 -1]
                              ["stone-storehouse" 4 -3] ["small-timber-house" -3 -3]
                              ["large-timber-house" 3 -7] ["lamp" 2 -1]])
          (concat [["stone-gate" x y :blue]]
                  (for [side [-1 1] i (range 3)]
                    [(if (= i 2) "stone-wall--corner" wall-id)
                     (+ x (* side (+ 82 (* dx i))))
                     (+ y (* side (+ 16 (* dy i))))])))))

(def scene-specs
  [["06-forest-village" [14 28] [14 28] village]
   ["07-developed" [25 25] [23 25] town]
   ["08-market" [22 9] [22 9] market]
   ["09-industry" [59 23] [59 23] works]
   ["10-farm" [62 33] [62 33] farms]
   ["11-fortified" [24 42] [24 45] :walls]
   ["12-riverside" [54 24] [54 25] [["watermill" -1 -2] ["timber-storehouse" 2 2]
                                     ["log-house" 5 -1] ["shelter" -2 2] ["wagon" 3 0]
                                     ["small-sawmill" 5 4] ["lamp" 0 1]]]
   ["13-blue" [25 25] [23 25] (mapv #(conj % :blue) (take 8 town))]
   ["14-red" [25 25] [23 25] (mapv #(conj % :red) (take 8 town))]
   ["15-neutral" [25 25] [23 25] (vec (take 8 town))]
   ["16-scale" [25 25] [23 25] [["hut" -4 0] ["stone-house" 0 -2] ["great-hall" 4 2]
                                 ["wood-watchtower" -5 -4] ["high-watchtower" 5 -4] ["bench" -2 1]]]
   ["17-depth" [25 25] [23 25] :depth]])

(defn actors [positions]
  (into {} (map-indexed (fn [i [x y]]
                          [(inc i) {:x x :y y :team (if (zero? i) :blue :red)
                                    :name (if (zero? i) "Blue" "Red") :hp 100 :max-hp 100}])
                        positions)))

(defn settlement-state [[scene [cx cy :as center] actor rows]]
  (let [placements (case rows
                     :walls (fortifications center)
                     :depth (blueprint center [["large-timber-house" 0 0]
                                               ["hut" -4 2] ["fortified-tower" 5 -3]])
                     (blueprint center rows))
        placements (if (= scene "12-riverside")
                     (assoc placements 0 ["watermill" (+ (* 47 64) 20) (+ (* 22 64) 37)])
                     placements)
        [id px py] (first placements)
        anchor-x (/ (- px 32) 64.0)
        anchor-y (/ (- py 37) 64.0)
        positions (case rows
                    :depth [[(- anchor-x 0.16) (+ anchor-y 0.84)] [(+ anchor-x 0.25) (- anchor-y 0.70)]]
                    (when actor [actor]))
        players (cond-> (actors positions)
                  (= scene "14-red") (update 1 assoc :team :red :name "Red"))]
    {:placements placements :objects layout/initial-objects :players players
     :match {:scores {:blue 0 :red 0}} :match-duration-ms 0}))

(defn show-placements! [placements]
  (reset! preview-assets (vec (mapcat structure-layers placements))))

(defn capture-settlement! [view state]
  (let [[_ [x y]] view]
    (show-placements! (:placements state))
    (let [prepared (render/prepare-viewport nil (:objects state)
                                          (render/camera {:x x :y y} 1920 946) render/game-scenery)]
      (SwingUtilities/invokeAndWait
       (bound-fn []
         (let [frame (doto (JFrame. "Settlement | Buildings Visual V2.0") (.setUndecorated true))]
           (try (capture-canyon! frame view state prepared)
                (finally (.dispose frame)))))))))

(def catalog-specs
  [["01-residential" "residential" 5 205]
   ["02-industry" "industry" 5 205]
   ["03-civic" "civic" 5 205]
   ["04-defence" "defence" 5 205]
   ["05-props" "decoration" 10 106]
   ["19-materials" "material" 7 112]
   ["20-wall-joints" "segment" 5 155]])

(defn comparison-scene! [folder]
  (let [reference (io/file ".settlement/buildings-comparison")
        old (assoc (staged-state :gameplay) :placements [])
        builds (filter (comp buildings/building? val) (:objects old))
        replacement {"house" "small-timber-house" "sawmill" "small-sawmill"
                     "watchtower" "wood-watchtower"}
        placements (for [[[x y] {:keys [kind team]}] builds]
                     [(get replacement (name kind) "hut") (+ (* 64 x) 32)
                      (+ (* 64 y) 37) team])
        new (assoc old :placements placements :objects (apply dissoc (:objects old) (map key builds)))]
    (.mkdirs reference)
    (binding [*output* reference]
      (capture-settlement! ["old" [25 25]] old)
      (capture-settlement! ["new" [25 25]] new))
    (comparison! folder "18-comparison" 2
                 [["../../../.settlement/buildings-comparison/old" "World V7.2"]
                  ["../../../.settlement/buildings-comparison/new" "Buildings Visual V2.0"]])))

(defn capture-catalog! [file models columns span]
  (SwingUtilities/invokeAndWait
   (bound-fn []
     (let [width (* columns span)
           height (* span (quot (+ (count models) (dec columns)) columns))
           scale (min 2.0 (/ (- span 25.0) (apply max (mapcat :sprite-size models))))
           target (BufferedImage. width height BufferedImage/TYPE_INT_RGB)
           panel (proxy [JPanel] []
                   (paintComponent [^java.awt.Graphics2D g]
                     (.setColor g (Color. 49 55 43))
                     (.fillRect g 0 0 width height)
                     (.setRenderingHint g RenderingHints/KEY_INTERPOLATION
                                        RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
                     (doseq [[i {asset :id ^BufferedImage image :image [w h] :sprite-size}]
                             (map-indexed vector models)
                             :let [left (* (mod i columns) span)
                                   top (* (quot i columns) span)
                                   sw (int (* w scale)) sh (int (* h scale))]]
                       (.drawImage g image (+ left (quot (- span sw) 2))
                                   (+ top (- span sh 22)) sw sh nil)
                       (.setColor g (Color. 238 227 203))
                       (.drawString g asset (+ left 6) (+ top span -6)))))
           g (.createGraphics target)]
       (.setSize panel width height)
       (try (.printAll panel g) (finally (.dispose g)))
       (ImageIO/write target "png" (io/file *output* (str file ".png")))))))

(defn capture-library! []
  (let [folder (io/file "docs/previews/buildings_visual_v2")]
    (.mkdirs folder)
    (binding [*output* folder]
      (doseq [[file category columns span] catalog-specs
              :let [models (models-in category)]]
        (capture-catalog! file models columns span))
      (doseq [spec scene-specs]
        (capture-settlement! spec (settlement-state spec)))
      (comparison-scene! folder))))

(defn open-building-viewer! []
  (let [done (promise)
        verify? (some #{"--verify-viewer"} *command-line-args*)]
    (SwingUtilities/invokeAndWait
     (fn []
       (let [window (JFrame. "Settlement | Buildings Visual V2.0")
             content (JPanel. (BorderLayout.))
             items (vec (concat (map first scene-specs) (map first catalog-specs) ["18-comparison"]))
             selector (JComboBox. (into-array String items))
             update! (fn []
                       (let [index (.getSelectedIndex selector)
                             ^BorderLayout arrangement (.getLayout content)
                             old (.getLayoutComponent arrangement BorderLayout/CENTER)]
                         (when old (.remove content old))
                         (if-let [[_ [x y] :as spec] (get scene-specs index)]
                           (let [state (settlement-state spec)
                                 panel (gui/create-map-panel x y)]
                             (show-placements! (:placements state))
                             (gui/set-map-scenery! panel render/game-scenery)
                             (gui/prime-map-viewport!
                              panel (render/prepare-viewport nil (:objects state)
                                                            (render/camera {:x x :y y} 1440 800)
                                                            render/game-scenery))
                             (gui/update-map panel (:players state) (:objects state))
                             (.add content panel BorderLayout/CENTER))
                           (let [path (io/file "docs/previews/buildings_visual_v2" (str (items index) ".png"))
                                 panel (if (.isFile path)
                                         (JLabel. (ImageIcon. (.getAbsolutePath path)))
                                         (JLabel. "Render the library once without --interactive."))]
                             (.add content (JScrollPane. panel) BorderLayout/CENTER)))
                         (.revalidate content)
                         (.repaint content)))]
         (.add content selector BorderLayout/NORTH)
         (.addActionListener selector (reify java.awt.event.ActionListener
                                       (actionPerformed [_ _] (update!))))
         (.addWindowListener window
                             (proxy [java.awt.event.WindowAdapter] []
                               (windowClosed [_] (deliver done true))))
         (.setDefaultCloseOperation window WindowConstants/DISPOSE_ON_CLOSE)
         (.setContentPane window content)
         (.setSize window 1440 840)
         (update!)
         (.setVisible window true)
         (when verify?
           (try (.setSelectedIndex selector 5)
                (.setSelectedIndex selector (count scene-specs))
                (finally (.dispose window)))))))
    @done))

(when-not (= ["--library"] (vec *command-line-args*))
  (with-building-preview
    #(cond
       (some #{"--interactive" "--verify-viewer"} *command-line-args*) (open-building-viewer!)
       (= "--scene" (first *command-line-args*))
       (let [id (second *command-line-args*)
             spec (first (filter (comp #{id} first) scene-specs))]
         (assert spec (str "Unknown preview scene " id))
         (binding [*output* (io/file "docs/previews/buildings_visual_v2")]
           (capture-settlement! spec (settlement-state spec))))
       :else (capture-library!)))
  (shutdown-agents))

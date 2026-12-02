(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_canyon_region.clj"))
(load-file "scripts/forest_visual_v2.clj")

(import '[java.awt BorderLayout Color]
        '[javax.swing JComboBox JPanel WindowConstants])

(defn demo-canopy-cell []
  (let [camera (render/camera {:x 13 :y 37} 900 650)
        layers (render/scene-sprites layout/initial-objects camera render/game-scenery)]
    (first (for [[x y :as p] (near [13 37] 5)
                 :when (not (layout/initial-objects p))
                 :let [{px :x py :y feet :foot-y}
                       (first (render/player-markers {1 {:x x :y y}}))]
                 :when (some (fn [{:keys [forest-v2-variant width height ^BufferedImage image]
                                   lx :x ly :y depth :foot-y}]
                               (let [u (- px lx) v (- py ly)]
                                 (and (some? forest-v2-variant) (<= feet depth)
                                      (<= 0 u (dec width)) (<= 0 v (dec height))
                                      (> (unsigned-bit-shift-right (.getRGB image u v) 24) 160))))
                             layers)]
             p))))

(defn forest-v2-views []
  (let [under (or (demo-canopy-cell) (throw (ex-info "No foliage over a walkable cell" {})))]
    [[["05-oak" [13 37] [13 38]] 0]
     [["06-birch" [11 14] nil] 1]
     [["07-pine" [42 35] nil] 5]
     [["08-spruce" [38 37] [37 37]] 6]
     [["09-mixed" [73 7] [73 7]] nil]
     [["10-clearing" [8 28] nil] nil]
     [["11-trail" [12 16] nil] nil]
     [["12-camp" [18 18] nil :camp] nil]
     [["13-edge" [55 28] nil] nil]
     [["14-water" [43 39] nil] nil]
     [["15-under-canopy" under under] nil]]))

(def species-names ["Oak" "Birch" "Maple" "Aspen" "Willow" "Pine" "Spruce" "Fir" "Larch"])
(def age-names ["young" "mature" "old"])

(defn catalog-panel [tiles columns span labels]
  (proxy [JPanel] []
    (paintComponent [^java.awt.Graphics2D g]
      (.setColor g (Color. 45 52 43))
      (.fillRect g 0 0 (.getWidth this) (.getHeight this))
      (.setRenderingHint g RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
      (doseq [[i ^BufferedImage tile] (map-indexed vector tiles)
              :let [x (* span (mod i columns)) y (* span (quot i columns))]]
        (.drawImage g tile x y (- span 15) (- span 15) nil)
        (.setColor g (Color. 241 231 203))
        (.drawString g (get labels i (str (inc i))) (+ x 5) (+ y span -3))))))

(defn save-catalog! [name tiles columns span labels]
  (SwingUtilities/invokeAndWait
   (bound-fn []
     (let [width (* columns span)
           height (* span (quot (+ (count tiles) (dec columns)) columns))
           panel (catalog-panel tiles columns span labels)
           image (BufferedImage. width height BufferedImage/TYPE_INT_RGB)
           g (.createGraphics image)]
       (.setSize panel width height)
       (try (.printAll panel g) (finally (.dispose g)))
       (ImageIO/write image "png" (io/file *output* (str name ".png")))))))

(defn interactive! [views verify?]
  (let [done (promise)
        reports ["01-trees" "02-ages" "03-leaf-comparison" "04-conifer-comparison"
                 "16-understory" "17-surfaces" "18-north"]]
    (SwingUtilities/invokeAndWait
     (fn []
       (let [window (JFrame. "Settlement | Forest Visual V2")
             content (JPanel. (BorderLayout.))
             chooser (JComboBox. (into-array String (concat (map ffirst views) reports)))
             show-view (fn []
                         (let [index (.getSelectedIndex chooser)
                               layout ^BorderLayout (.getLayout content)
                               old (.getLayoutComponent layout BorderLayout/CENTER)]
                           (when old (.remove content old))
                           (if-let [[[name [x y] :as view] stand] (get views index)]
                             (let [state (scene-state view)
                                   panel (gui/create-map-panel x y)]
                               (reset! demo-stand stand)
                               (gui/set-map-scenery! panel render/game-scenery)
                               (gui/prime-map-viewport!
                                panel (render/prepare-viewport nil (:objects state)
                                                              (render/camera {:x x :y y} 1440 810)
                                                              render/game-scenery))
                               (gui/update-map panel (:players state) (:objects state))
                               (.add content panel BorderLayout/CENTER))
                             (let [file (io/file "docs/previews/forest_visual_v2"
                                                 (str (nth reports (- index (count views))) ".png"))
                                   label (if (.isFile file)
                                           (JLabel. (javax.swing.ImageIcon. (.getAbsolutePath file)))
                                           (JLabel. "Run without --interactive to render the catalogs."))]
                               (.add content (javax.swing.JScrollPane. label) BorderLayout/CENTER)))
                           (.revalidate content)
                           (.repaint content)))]
         (.add content chooser BorderLayout/NORTH)
         (.addActionListener chooser (reify java.awt.event.ActionListener (actionPerformed [_ _] (show-view))))
         (.addWindowListener window (proxy [java.awt.event.WindowAdapter] [] (windowClosed [_] (deliver done true))))
         (.setDefaultCloseOperation window WindowConstants/DISPOSE_ON_CLOSE)
         (.setContentPane window content)
         (.setSize window 1440 850)
         (show-view)
         (.setVisible window true)
         (when verify?
           (try
             (.setSelectedIndex chooser (dec (count views)))
             (assert (= (dec (count views)) (.getSelectedIndex chooser)))
             (.setSelectedIndex chooser (count views))
             (finally (.dispose window)))))))
    @done))

(defn capture-v2! [views]
  (let [folder (io/file "docs/previews/forest_visual_v2")]
    (.mkdirs folder)
    (binding [*output* folder]
      (doseq [[scene stand] views]
        (reset! demo-stand stand)
        (with-redefs [capture! capture-canyon!]
          (capture-scenes! "Settlement | Forest Visual V2" [scene] nil)))
      (reset! demo-stand nil)
      (with-redefs [capture! capture-canyon!]
        (capture-scenes! "Settlement | Forest Visual V2"
                         [["compare-leaf" [13 37] [13 38]] ["compare-pine" [38 37] [37 37]]] nil))
      (save-catalog! "01-trees" @v2-trees 9 152
                     (vec (for [species species-names age age-names] (str species " / " age))))
      (save-catalog! "02-ages" (mapv @v2-trees [0 1 2 18 19 20]) 3 252
                     (vec (concat (map #(str "Oak / " %) age-names) (map #(str "Spruce / " %) age-names))))
      (save-catalog! "16-understory" @v2-props 9 80 [])
      (save-catalog! "17-surfaces" @v2-soil 6 117 [])
      (overview! "18-north" [0 0 6400 3200])
      (doseq [[output original prototype final]
              [["03-leaf-comparison" "04-deciduous" "07-deciduous" "compare-leaf"]
               ["04-conifer-comparison" "05-conifer" "08-conifer" "compare-pine"]]]
        (comparison! folder output 3 [[(str "../world_v7_1_final/" original) "World V7.1.4"]
                                      [(str "../world_v7_2_1/" prototype) "World V7.2.1"]
                                      [final "Forest Visual V2"]])
        (io/delete-file (io/file folder (str final ".png")))))))

(when-not (= ["--library"] (vec *command-line-args*))
  (with-forest-v2
    #(let [views (forest-v2-views)]
       (if (some #{"--interactive" "--verify-viewer"} *command-line-args*)
         (interactive! views (some #{"--verify-viewer"} *command-line-args*))
         (capture-v2! views))))
  (shutdown-agents))

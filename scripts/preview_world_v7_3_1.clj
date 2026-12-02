(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_forest_visual_v2.clj"))
(require '[settlement.building-ui :as building-ui]
         '[settlement.ui-theme :as theme])

(defn architecture-fixture []
  (with-redefs [world/world (ref (world/get-world))]
    (assert (world/add-player 1 "Синий" :blue))
    (assert (world/add-player 2 "Красный" :red))
    (doseq [id [1 2]] (world/change-player-items! id {:wood 100 :stone 100}))
    (let [before (world/get-world)
          house (build-near! 1 [23 24] :house)
          built (world/get-world)
          approach (fn [state target]
                     (let [footprint (set (buildings/cells target (get-in state [:objects target])))]
                       (first (filter #(and (not (footprint %)) (world/free-cell? state %))
                                      (mapcat layout/neighbors footprint)))))
          [px py :as player] (approach built house)
          _ (place-actor! 1 player)
          preview (update-in before [:players 1] assoc :x px :y py)
          red-house (build-near! 2 [30 25] :house)
          sawmill (build-near! 1 [22 21] :sawmill)
          mine (build-near! 2 [30 20] :mine)
          tower (build-near! 1 [26 20] :watchtower)
          [fx fy :as fence] (first
            (for [[x y :as p] (near [24 28] 8)
                  :let [points [p [(inc x) y] [(+ x 2) y] [(+ x 2) (inc y)]]
                        state (world/get-world)]
                  :when (every? #(and (not (buildings/protected-cells %))
                                       (world/free-cell? state %)) points)]
              p))]
      (doseq [p [fence [(inc fx) fy] [(+ fx 2) fy] [(+ fx 2) (inc fy)]]]
        (place-actor! 1 (first (filter #(world/free-cell? (world/get-world) %) (layout/neighbors p))))
        (assert (= :ok (:status (world/build! 1 :fence p))) p))
      (let [settled (world/get-world)
            target-id (get-in settled [:objects house :building-id])
            tick (atom 0)
            strike! (fn [sequence]
                      (with-redefs [world/now-ns #(swap! tick + 1100000000)]
                        (assert (= :ok (:status (world/attack-building! 2 house target-id sequence)))
                                sequence)))]
        (place-actor! 2 (approach settled house))
        (doseq [n (range 1 6)] (strike! n))
        (let [damage (world/get-world)]
          (assert (= 150 (get-in damage [:objects house :hp])))
          (place-actor! 1 (approach damage house))
          (assert (= :ok (:status (world/repair-building! 1 house target-id 1))))
          (let [repair (world/get-world)]
            (assert (= 160 (get-in repair [:objects house :hp])))
            (doseq [n (range 6 22)] (strike! n))
            (assert (nil? (get-in (world/get-world) [:objects house])))
            {:before preview :built built :settled settled :damage damage :repair repair
             :destroyed (world/get-world) :house house :red-house red-house :sawmill sawmill
             :mine mine :tower tower :fence fence}))))))

(defn architecture-shot! [[name [cx cy] state overlay?] house]
  (let [camera (render/camera {:x cx :y cy} 1920 946)
        prepared (render/prepare-viewport nil (:objects state) camera render/game-scenery)]
    (SwingUtilities/invokeAndWait
     (bound-fn []
       (let [frame (doto (JFrame. "Settlement World V7.3.1") (.setUndecorated true))]
         (try
           (if-not overlay?
             (capture-canyon! frame [name [cx cy]] state prepared)
             (let [panel (gui/create-map-panel cx cy)
                   ui (gui/create-resource-panel {})
                   content (:panel (gui/create-game-content panel ui
                                                            (doto (JProgressBar.) (.setVisible false))
                                                            (JLabel.)))
                   host (settlement.viewport/host content)
                   image (BufferedImage. 1440 810 BufferedImage/TYPE_INT_RGB)
                   graphics (.createGraphics image)]
               (try
                 (gui/set-map-scenery! panel render/game-scenery)
                 (gui/prime-map-viewport! panel prepared)
                 (gui/update-map panel (:players state) (:objects state))
                 (gui/update-player-panels! ui state 1)
                 (.putClientProperty panel :settlement.gui/overlay
                   (fn [g c x y]
                     (building-ui/draw-preview! g c x y {:type :building :kind :house :team :blue}
                                                house :ok)))
                 (.setContentPane frame host)
                 (.setSize frame 1440 810)
                 (.setVisible frame true)
                 (.validate frame)
                 (.printAll host graphics)
                 (ImageIO/write image "png" (io/file *output* (str name ".png")))
                 (finally (.dispose graphics)))))
           (finally (.dispose frame))))))))

(defn capture-architecture! []
  (assert config/architecture-integrated?)
  (let [{:keys [before built settled damage repair destroyed house red-house sawmill mine tower fence]}
        (architecture-fixture)
        folder (io/file "docs/previews/world_v7_3_1")
        scratch (io/file ".settlement/v731-compare")
        center (fn [[x y]] [(+ x 0.5) (+ y 0.5)])
        [hx hy] house
        [tx ty] tower
        outside (fn [row]
                  (or (first (filter #(world/free-cell? settled %)
                                     [[tx row] [(inc tx) row] [(dec tx) row] [(+ tx 2) row]]))
                      (throw (ex-info "No free depth-preview cell" {:tower tower :row row}))))
        [front-x front-y] (outside (inc ty))
        [back-x back-y] (outside (dec ty))
        depth (-> settled
                  (update-in [:players 1] assoc :x front-x :y front-y)
                  (update-in [:players 2] assoc :x back-x :y back-y))]
    (.mkdirs folder)
    (.mkdirs scratch)
    (binding [*output* folder]
      (when-not (some #{"--recheck-closeups"} *command-line-args*)
        (overview! "01-overview" [0 0 6400 6400]))
      (doseq [shot [["02-existing-settlement" [33 25] before]
                    ["03-house-player" (center house)
                     (update-in built [:players 1] assoc :x (inc hx) :y (+ hy 2))]
                    ["04-production" [26 21] settled]
                    ["05-sawmill" (center sawmill) settled]
                    ["06-mine" (center mine) settled]
                    ["07-watchtower" (center tower) settled]
                    ["08-blue" [23 22] settled]
                    ["09-red" (center red-house) settled]
                    ["10-two-teams" [27 24] settled]
                    ["11-construction-preview" (center house) before true]
                    ["12-built" (center house) built]
                    ["13-damage" (center house) damage]
                    ["14-repair" (center house) repair]
                    ["15-destruction" (center house) destroyed]
                    ["16-straight-fence" (center fence) settled]
                    ["17-fence-corner" (mapv + (center fence) [2 1]) settled]
                    ["18-depth" (center tower) depth]
                    ["19-forest-resources" [22 24] settled]]
              :when (or (not (some #{"--recheck-closeups"} *command-line-args*))
                        (#{"11-construction-preview" "18-depth"} (first shot)))]
        (architecture-shot! shot house)))
    (when-not (some #{"--recheck-closeups"} *command-line-args*)
    (binding [*output* scratch]
      (with-redefs [config/architecture-integrated? false]
        (architecture-shot! ["stable" [26 24] settled] house))
      (architecture-shot! ["integrated" [26 24] settled] house))
    (comparison! folder "20-comparison" 2
                 [["../../../.settlement/v731-compare/stable" "World V7.2 Final"]
                  ["../../../.settlement/v731-compare/integrated" "World V7.3.1"]])
    (SwingUtilities/invokeAndWait
     (fn []
       (let [window (doto (JFrame. "Settlement video modes") (.setUndecorated true))
             original @theme/settings
             device (.getDevice (.getGraphicsConfiguration window))]
         (try
           (.setContentPane window (settlement.viewport/host (gui/create-map-panel 26 24)))
           (swap! theme/settings assoc :fullscreen false)
           (theme/style-window! window)
           (.setVisible window true)
           (assert (nil? (.getFullScreenWindow device)))
           (swap! theme/settings assoc :fullscreen true)
           (theme/style-window! window)
           (assert (= window (.getFullScreenWindow device)))
           (swap! theme/settings assoc :fullscreen false)
           (theme/style-window! window)
           (assert (nil? (.getFullScreenWindow device)))
           (println {:swing-modes :verified})
           (finally
             (.setFullScreenWindow device nil)
             (reset! theme/settings original)
             (.dispose window)))))))))

(when-not (= ["--library"] (vec *command-line-args*))
  (capture-architecture!)
  (shutdown-agents))

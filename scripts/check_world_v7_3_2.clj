(require '[settlement.buildings :as buildings]
         '[settlement.client :as client]
         '[settlement.config :as config]
         '[settlement.gui :as gui]
         '[settlement.layout :as layout]
         '[settlement.server :as server]
         '[settlement.ui-theme :as theme]
         '[settlement.viewport :as viewport]
         '[settlement.world :as world])
(import '[java.net InetAddress ServerSocket]
        '[javax.swing JFrame SwingUtilities])

(assert config/settlement-design?)
(let [objects layout/initial-objects
      open (layout/reachable-cells objects layout/spawn-position)
      gates (sort (keep #(when (:gate? %) (:cell %)) (vals layout/settlement-placements)))]
  (assert (buildings/access-safe? {:players {}} objects))
  (assert (= 1 (count gates)))
  (let [original world/add-player
        starts (zipmap [9561 9562] (map #(update % 1 inc) gates))]
    (with-redefs [world/add-player
                  (fn [id name team]
                    (when (original id name team)
                      (when-let [[x y] (starts id)]
                        (dosync (alter world/world update-in [:players id] assoc :x x :y y)))
                      true))]
      (with-open [listener (ServerSocket. 0 16 (InetAddress/getLoopbackAddress))]
        (let [worker (future (server/serve! listener))]
          (try
            (doseq [[id gate] (map vector [9561 9562] gates)]
              (let [connection (client/connect "127.0.0.1" (.getLocalPort listener))
                    request #(client/request connection %)
                    move #(request {:type :move :player-id id :direction %})
                    pos #(let [actor (get-in (request {:type :state}) [:world :players id])]
                           ((juxt :x :y) actor))]
                (try
                  (assert (= :ok (:status (request {:type :register :client-kind :human
                                                   :player-id id :name "Gate audit"}))))
                  (assert (= :ok (:status (move :up))))
                  (assert (= gate (pos)))
                  (assert (= :object-blocked (:code (move :left))))
                  (assert (= :object-blocked (:code (move :right))))
                  (assert (= :ok (:status (move :up))))
                  (assert (= (update gate 1 dec) (pos)))
                  (finally (client/close-connection connection)))))
            (finally
              (.close listener)
              (deref worker 3000 nil)))))))
  (println {:geometry (hash [objects layout/road-cells layout/mountain-region layout/canyon-region])
            :resources (count (filter (comp #{:tree :stone} val) objects))
            :open (count open) :blocked (count objects)
            :placements (count layout/settlement-placements)
            :relocated (count layout/settlement-moved-resources)
            :models (count (set (map :model (vals layout/settlement-placements))))
            :districts (frequencies (map :district (vals layout/settlement-placements)))
            :surfaces (frequencies (vals layout/settlement-surfaces)) :tcp-gates gates}))

(SwingUtilities/invokeAndWait
 (fn []
   (let [frame (doto (JFrame. "World V7.3.2 display audit") (.setUndecorated true))
         previous @theme/settings
         device (.getDevice (.getGraphicsConfiguration frame))]
     (try
       (.setContentPane frame (viewport/host (gui/create-map-panel 25 22)))
       (swap! theme/settings assoc :fullscreen false)
       (theme/style-window! frame)
       (.setVisible frame true)
       (assert (nil? (.getFullScreenWindow device)))
       (swap! theme/settings assoc :fullscreen true)
       (theme/style-window! frame)
       (assert (= frame (.getFullScreenWindow device)))
       (swap! theme/settings assoc :fullscreen false)
       (theme/style-window! frame)
       (assert (nil? (.getFullScreenWindow device)))
       (println {:swing-modes :verified})
       (finally
         (.setFullScreenWindow device nil)
         (reset! theme/settings previous)
         (.dispose frame))))))
(shutdown-agents)

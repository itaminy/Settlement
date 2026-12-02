(require '[clojure.java.io :as io]
         '[settlement.client :as client])
(import '[java.awt.image BufferedImage]
        '[javax.imageio ImageIO]
        '[javax.swing SwingUtilities])

(def observer-id (parse-long (or (first *command-line-args*) "42")))
(def folder (io/file "docs/previews/final_release"))

(defn on-edt [operation]
  (let [result (promise)]
    (SwingUtilities/invokeAndWait #(deliver result (operation)))
    @result))

(defn assert-ok [response]
  (assert (= :ok (:status response)) (select-keys response [:status :code]))
  response)

(defn observe [port]
  (let [connection (client/connect "127.0.0.1" port)
        credentials (try
                      (assert-ok (client/request connection {:type :register :player-id observer-id
                                                             :name "Аудит Swing" :client-kind :human}))
                      (finally (client/close-connection connection)))]
    (Thread/sleep 250)
    (let [next (client/connect "127.0.0.1" port)]
      (assert-ok (client/request next (assoc (select-keys credentials [:token :server-instance])
                                            :type :login :player-id observer-id)))
      next)))

(def connections {:red (observe 5000) :blue (observe 5001)})
(println {:observer observer-id :reconnected (keys connections)})
(require '[settlement.gui :as gui]
         '[settlement.inventory :as inventory]
         '[settlement.layout :as layout]
         '[settlement.ui-theme :as theme])

(defn snapshot [connection]
  (:world (assert-ok (client/request connection {:type :state}))))

(defn await-state [condition]
  (let [limit (+ (System/nanoTime) 15000000000)]
    (loop []
      (if-let [value (condition)]
        value
        (if (< (System/nanoTime) limit)
          (do (Thread/sleep 125) (recur))
          (throw (ex-info "Timed out waiting for Swing or the server" {})))))))

(defn frame-shot! [frame filename]
  (on-edt
   (fn []
     (let [content (.getContentPane frame)
           image (BufferedImage. (.getWidth content) (.getHeight content) BufferedImage/TYPE_INT_RGB)
           g (.createGraphics image)]
       (try
         (.printAll content g)
         (assert (ImageIO/write image "png" (io/file folder (str filename ".png"))))
         (finally (.dispose g)))))))

(defn check-completion! [connection winner]
  (let [before (snapshot connection)
        match (:match before)
        match-id (:match-id before 0)
        filename (if (= winner :blue) "01-victory" "02-defeat")
        expected-title (if (= winner :blue) "Победа!" "Поражение!")]
    (assert (= winner (:winner match)))
    (assert (>= (get-in match [:scores winner]) 100))
    (assert (= :blue (get-in before [:players observer-id :team])))
    (doseq [message [{:type :move :direction :up}
                     {:type :build :building-type :house :position [21 26]}
                     {:type :craft :tool :axe}]]
      (assert (= :match-finished
                 (:code (client/request connection (assoc message :match-id match-id
                                                          :player-id observer-id))))))
    (Thread/sleep 300)
    (let [after (snapshot connection)]
      (assert (= match (:match after)))
      (assert (= (:match-duration-ms before) (:match-duration-ms after))))
    (let [{:keys [frame match-screen]} (on-edt #(gui/open-game-window
                                                connection observer-id {:world before}
                                                (fn []) (fn [])))]
      (try
        (assert (on-edt #(= expected-title (.getText (:title match-screen)))))
        (frame-shot! frame filename)
        (let [original @theme/settings]
          (try
            (on-edt (fn []
                      (swap! theme/settings assoc :fullscreen true)
                      (theme/style-window! frame)
                      (assert (= frame (.. frame getGraphicsConfiguration getDevice getFullScreenWindow)))))
            (finally
              (on-edt (fn []
                        (swap! theme/settings assoc :fullscreen false)
                        (theme/style-window! frame)
                        (reset! theme/settings original))))))
        (on-edt #(.doClick (:button match-screen)))
        (let [fresh (await-state #(let [state (snapshot connection)]
                                   (when (= (inc match-id) (:match-id state)) state)))]
          (assert (= {:scores {:blue 0 :red 0} :winner nil :phase :active} (:match fresh)))
          (assert (= layout/initial-objects (:objects fresh)))
          (assert (= 4 (count (:bandits fresh))))
          (assert (= (set (keys (:players before))) (set (keys (:players fresh)))))
          (assert (every? #(= inventory/empty-inventory (:inventory %)) (vals (:players fresh))))
          (assert (= (count (:players fresh))
                     (count (set (map (juxt :x :y) (vals (:players fresh)))))))
          (await-state #(on-edt (fn [] (when-not (.isVisible (:panel match-screen)) true))))
          (frame-shot! frame (if (= winner :blue) "03-restart-blue" "04-restart-red"))
          (println {:winner winner :match match :server-duration-ms (:match-duration-ms before)
                    :restored-objects (count (:objects fresh)) :restart (:match-id fresh)
                    :bandit-stats (:bandit-stats before)}))
        (finally (on-edt #(.dispose frame)))))))

(.mkdirs folder)
(let [deadline (+ (System/nanoTime) 4800000000000)]
  (try
    (loop [pending connections]
      (when (seq pending)
        (assert (< (System/nanoTime) deadline) "Match audit timed out")
        (if-let [[winner connection] (some (fn [[winner connection :as item]]
                                             (when (= :finished (get-in (snapshot connection) [:match :phase])) item))
                                           pending)]
          (do (check-completion! connection winner) (recur (dissoc pending winner)))
          (do (Thread/sleep 2000) (recur pending)))))
    (finally
      (doseq [connection (vals connections)]
        (client/close-connection connection)))))
(shutdown-agents)
